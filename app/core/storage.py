"""File storage for logos, photos and any other uploads.

Two backends behind one interface (put / get / delete, plus async aput / aget / adelete for routes):
- PixelVault (https://pixelvault.vrindavanvatika.co.in): every file is sent to POST /files and kept as-is.
  Its keys look like 'pv/<file_id>'.
- Local disk (a Docker volume): keys are relative paths like 'tenants/<id>/logo.png'.

With STORAGE_BACKEND=pixelvault new files go to PixelVault, and keys saved earlier on local disk
are still read from disk, so nothing already uploaded breaks.
"""

import io
import logging
from pathlib import Path, PurePosixPath

import httpx
from PIL import Image, ImageOps, UnidentifiedImageError

from app.core.config import get_settings
from app.core.errors import ApiError, bad_request

log = logging.getLogger(__name__)

ALLOWED_FORMATS = {"PNG": "png", "JPEG": "jpg", "WEBP": "webp"}
PV_PREFIX = "pv/"


class LocalStorage:
    def __init__(self, root: str):
        self.root = Path(root).resolve()
        self.root.mkdir(parents=True, exist_ok=True)

    def _path(self, key: str) -> Path:
        p = (self.root / key).resolve()
        if self.root not in p.parents:
            raise ValueError("bad storage key")
        return p

    def put(self, key: str, data: bytes) -> str:
        p = self._path(key)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(data)
        return key

    def get(self, key: str) -> bytes | None:
        p = self._path(key)
        return p.read_bytes() if p.exists() else None

    def delete(self, key: str) -> None:
        p = self._path(key)
        if p.exists():
            p.unlink()

    async def aput(self, key: str, data: bytes) -> str:
        return self.put(key, data)

    async def aget(self, key: str) -> bytes | None:
        return self.get(key)

    async def adelete(self, key: str) -> None:
        self.delete(key)


def _content_type(name: str) -> str:
    return {
        ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".webp": "image/webp",
        ".pdf": "application/pdf", ".xlsx": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    }.get(PurePosixPath(name).suffix.lower(), "application/octet-stream")


def _owner(key: str) -> str:
    """PixelVault's user_id: the venue's tenant id for 'tenants/<id>/...' keys, else 'eventflow'."""
    parts = key.split("/")
    return parts[1] if len(parts) > 2 and parts[0] == "tenants" else "eventflow"


def _file_id(body) -> str:
    """The id from the /files answer. Accepts {'file_id': ...}, {'id': ...} or the same under 'file' / 'data'."""
    if isinstance(body, dict):
        for k in ("file_id", "id", "object_id"):
            if isinstance(body.get(k), (str, int)):
                return str(body[k])
        for k in ("file", "data", "meta"):
            if isinstance(body.get(k), dict):
                try:
                    return _file_id(body[k])
                except ValueError:
                    pass
    raise ValueError(f"PixelVault answer has no file id: {str(body)[:200]}")


class PixelVaultStorage:
    """New files go to PixelVault; old local keys are still read from (and deleted on) local disk."""

    def __init__(self, base_url: str, api_key: str | None, local: LocalStorage, timeout: float = 20.0):
        self.base = base_url.rstrip("/")
        self.headers = {"X-API-Key": api_key} if api_key else {}
        self.timeout = timeout
        self.local = local
        self._sync: httpx.Client | None = None
        self._async: httpx.AsyncClient | None = None

    # -- clients (kept open, so connections are reused)
    @property
    def sync(self) -> httpx.Client:
        if self._sync is None:
            self._sync = httpx.Client(base_url=self.base, headers=self.headers, timeout=self.timeout)
        return self._sync

    @property
    def aclient(self) -> httpx.AsyncClient:
        if self._async is None:
            self._async = httpx.AsyncClient(base_url=self.base, headers=self.headers, timeout=self.timeout)
        return self._async

    @staticmethod
    def _fail(what: str, e: Exception) -> ApiError:
        log.error("PixelVault %s failed: %s", what, e)
        return ApiError(502, "storage_unavailable", "Could not save the file right now. Please try again.")

    @staticmethod
    def _id(key: str) -> str:
        return key[len(PV_PREFIX):]

    # -- sync (PDF building and other non-async code)
    def put(self, key: str, data: bytes) -> str:
        name = PurePosixPath(key).name
        try:
            r = self.sync.post("/files", params={"user_id": _owner(key)}, files={"file": (name, data, _content_type(name))})
            r.raise_for_status()
            return PV_PREFIX + _file_id(r.json())
        except (httpx.HTTPError, ValueError) as e:
            raise self._fail("upload", e) from e

    def get(self, key: str) -> bytes | None:
        if not key.startswith(PV_PREFIX):
            return self.local.get(key)
        try:
            r = self.sync.get(f"/files/{self._id(key)}")
            if r.status_code == 404:
                return None
            r.raise_for_status()
            return r.content
        except httpx.HTTPError as e:
            log.error("PixelVault download failed: %s", e)
            return None

    def delete(self, key: str) -> None:
        if not key.startswith(PV_PREFIX):
            return self.local.delete(key)
        try:
            self.sync.delete(f"/files/{self._id(key)}")
        except httpx.HTTPError as e:
            log.warning("PixelVault delete failed (left behind): %s", e)

    # -- async (routes)
    async def aput(self, key: str, data: bytes) -> str:
        name = PurePosixPath(key).name
        try:
            r = await self.aclient.post("/files", params={"user_id": _owner(key)}, files={"file": (name, data, _content_type(name))})
            r.raise_for_status()
            return PV_PREFIX + _file_id(r.json())
        except (httpx.HTTPError, ValueError) as e:
            raise self._fail("upload", e) from e

    async def aget(self, key: str) -> bytes | None:
        if not key.startswith(PV_PREFIX):
            return self.local.get(key)
        try:
            r = await self.aclient.get(f"/files/{self._id(key)}")
            if r.status_code == 404:
                return None
            r.raise_for_status()
            return r.content
        except httpx.HTTPError as e:
            log.error("PixelVault download failed: %s", e)
            return None

    async def adelete(self, key: str) -> None:
        if not key.startswith(PV_PREFIX):
            return self.local.delete(key)
        try:
            await self.aclient.delete(f"/files/{self._id(key)}")
        except httpx.HTTPError as e:
            log.warning("PixelVault delete failed (left behind): %s", e)


Storage = LocalStorage | PixelVaultStorage
_storage: Storage | None = None


def local_root() -> Path:
    """The local disk folder (old uploads; the console's disk figures)."""
    s = get_storage()
    return s.local.root if isinstance(s, PixelVaultStorage) else s.root


def get_storage() -> Storage:
    global _storage
    if _storage is None:
        s = get_settings()
        local = LocalStorage(s.storage_dir)
        _storage = PixelVaultStorage(s.pixelvault_url, s.pixelvault_api_key, local) if s.storage_backend == "pixelvault" else local
    return _storage


def _open_image(data: bytes) -> Image.Image:
    limit = get_settings().max_upload_mb * 1024 * 1024
    if len(data) > limit:
        raise bad_request("file_too_big", f"File is bigger than {get_settings().max_upload_mb} MB.")
    Image.MAX_IMAGE_PIXELS = get_settings().max_image_pixels
    try:
        img = Image.open(io.BytesIO(data))
        if img.width * img.height > get_settings().max_image_pixels:
            raise bad_request("image_too_big", "This photo is too large. Please use a smaller photo.")
        img.load()
    except Image.DecompressionBombError as e:
        raise bad_request("image_too_big", "This photo is too large. Please use a smaller photo.") from e
    except (UnidentifiedImageError, OSError) as e:
        raise bad_request("not_an_image", "Please upload a PNG, JPG or WEBP image.") from e
    if img.format not in ALLOWED_FORMATS:
        raise bad_request("not_an_image", "Please upload a PNG, JPG or WEBP image.")
    return img


# Saved images are never bigger than MAX_IMAGE_KB (1 MB by default). Smaller files are tried in this order:
# a lower JPEG quality first (hardly visible), then fewer pixels. Below this size we stop shrinking.
_JPEG_QUALITIES = (85, 75, 65, 55)
_SHRINK = 0.8
_MIN_SIDE = 320


def _limit_bytes() -> int:
    return get_settings().max_image_kb * 1024


def _smaller(img: Image.Image) -> Image.Image | None:
    w, h = img.size
    if max(w, h) <= _MIN_SIDE:
        return None
    return img.resize((max(1, round(w * _SHRINK)), max(1, round(h * _SHRINK))), Image.Resampling.LANCZOS)


def _encode_png(img: Image.Image) -> bytes:
    out = io.BytesIO()
    img.save(out, format="PNG", optimize=True)
    return out.getvalue()


def _encode_jpeg(img: Image.Image, quality: int) -> bytes:
    out = io.BytesIO()
    img.save(out, format="JPEG", quality=quality, optimize=True, progressive=True)
    return out.getvalue()


def fit_png(img: Image.Image) -> bytes:
    """PNG (keeps transparency) of at most MAX_IMAGE_KB: full colour, then 256 colours, then smaller."""
    limit = _limit_bytes()
    while True:
        data = _encode_png(img)
        if len(data) <= limit:
            return data
        # 256 colours look the same for nearly every logo and are several times smaller.
        data = _encode_png(img.quantize(256, method=Image.Quantize.FASTOCTREE))
        if len(data) <= limit:
            return data
        smaller = _smaller(img)
        if smaller is None:
            return data
        img = smaller


def fit_jpeg(img: Image.Image) -> bytes:
    """JPEG of at most MAX_IMAGE_KB: lower the quality step by step, then the size."""
    limit = _limit_bytes()
    while True:
        for q in _JPEG_QUALITIES:
            data = _encode_jpeg(img, q)
            if len(data) <= limit:
                return data
        smaller = _smaller(img)
        if smaller is None:
            return data
        img = smaller


def clean_logo(data: bytes) -> bytes:
    """Re-encode as PNG (keeps transparency), max 1024px, no metadata, at most MAX_IMAGE_KB."""
    img = _open_image(data)
    img.thumbnail((1024, 1024))
    if img.mode not in ("RGB", "RGBA"):
        img = img.convert("RGBA")
    return fit_png(img)


def clean_photo(data: bytes, max_px: int = 1024) -> bytes:
    """Re-encode as JPEG, fix rotation, max [max_px] (1024 for faces, larger for bills), strip EXIF (location etc.),
    and compress to at most MAX_IMAGE_KB."""
    img = ImageOps.exif_transpose(_open_image(data))
    img.thumbnail((max_px, max_px))
    img = img.convert("RGB")
    return fit_jpeg(img)
