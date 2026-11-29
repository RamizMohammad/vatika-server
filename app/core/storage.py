"""File storage for logos and worker photos.

Local disk for now (a Docker volume). Keys are relative paths so an S3-compatible
backend can replace this later without changing the database.
"""

import io
from pathlib import Path

from PIL import Image, ImageOps, UnidentifiedImageError

from app.core.config import get_settings
from app.core.errors import bad_request

ALLOWED_FORMATS = {"PNG": "png", "JPEG": "jpg", "WEBP": "webp"}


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


_storage: LocalStorage | None = None


def get_storage() -> LocalStorage:
    global _storage
    if _storage is None:
        _storage = LocalStorage(get_settings().storage_dir)
    return _storage


def _open_image(data: bytes) -> Image.Image:
    limit = get_settings().max_upload_mb * 1024 * 1024
    if len(data) > limit:
        raise bad_request("file_too_big", f"File is bigger than {get_settings().max_upload_mb} MB.")
    try:
        img = Image.open(io.BytesIO(data))
        img.load()
    except (UnidentifiedImageError, OSError) as e:
        raise bad_request("not_an_image", "Please upload a PNG, JPG or WEBP image.") from e
    if img.format not in ALLOWED_FORMATS:
        raise bad_request("not_an_image", "Please upload a PNG, JPG or WEBP image.")
    return img


def clean_logo(data: bytes) -> bytes:
    """Re-encode as PNG (keeps transparency), max 1024px, no metadata."""
    img = _open_image(data)
    img.thumbnail((1024, 1024))
    if img.mode not in ("RGB", "RGBA"):
        img = img.convert("RGBA")
    out = io.BytesIO()
    img.save(out, format="PNG", optimize=True)
    return out.getvalue()


def clean_photo(data: bytes, max_px: int = 1024) -> bytes:
    """Re-encode as JPEG, fix rotation, max [max_px] (1024 for faces, larger for bills), strip EXIF (location etc.)."""
    img = ImageOps.exif_transpose(_open_image(data))
    img.thumbnail((max_px, max_px))
    img = img.convert("RGB")
    out = io.BytesIO()
    img.save(out, format="JPEG", quality=85)
    return out.getvalue()
