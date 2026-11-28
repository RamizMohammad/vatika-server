"""Invoice, receipt and booking confirmation letter as PDF (fpdf2 + bundled Poppins).

Poppins covers English, Hindi (Devanagari) and the ₹ sign. Hindi needs text shaping, which uses
uharfbuzz when installed (it is in requirements.txt).
"""

from datetime import date, datetime
from decimal import Decimal
from pathlib import Path
from zoneinfo import ZoneInfo

from fpdf import FPDF

from app.core.storage import get_storage
from app.core.text import display_phone
from app.models import Booking, LineItem, Payment, Tenant
from app.schemas.bookings import BookingDetailOut, Totals
from app.services.billing import amount_in_words, inr, line_amount

FONT_DIR = Path(__file__).resolve().parent.parent / "assets" / "fonts"
INK = (31, 35, 64)
SOFT = (91, 96, 122)
LINE = (230, 225, 214)

DEFAULT_TERMS = [
    "Advance once paid is not refundable if the booking is cancelled by the customer.",
    "Full payment is due before the first event starts.",
    "Music and lights must stop at the time allowed by local rules.",
    "Any damage to the venue will be charged at actual cost.",
]

METHOD = {"cash": "Cash", "upi": "UPI", "bank": "Bank transfer", "cheque": "Cheque", "other": "Other"}


def _rgb(hex_color: str | None, fallback=(108, 76, 241)) -> tuple[int, int, int]:
    try:
        h = (hex_color or "").lstrip("#")
        return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)
    except (ValueError, IndexError):
        return fallback


def _d(d: date) -> str:
    return d.strftime("%d %b %Y")


class VenuePDF(FPDF):
    def __init__(self, tenant: Tenant, title: str):
        super().__init__(format="A4", unit="mm")
        self.tenant = tenant
        self.doc_title = title
        self.brand = _rgb(tenant.brand_color)
        self.add_font("Poppins", "", str(FONT_DIR / "Poppins-Regular.ttf"))
        self.add_font("Poppins", "B", str(FONT_DIR / "Poppins-Bold.ttf"))
        self.add_font("Poppins", "I", str(FONT_DIR / "Poppins-Medium.ttf"))  # 'I' slot used as medium weight
        try:
            self.set_text_shaping(True)
        except Exception:  # noqa: BLE001 - uharfbuzz missing: English still prints fine
            pass
        self.set_auto_page_break(True, margin=22)
        self.set_margins(16, 14, 16)
        self.set_title(f"{title} - {tenant.name}")
        self.set_author(tenant.name)
        self.set_creator("EventFlow")
        self.add_page()

    def header(self):
        t = self.tenant
        self.set_fill_color(*self.brand)
        self.rect(0, 0, self.w, 4, "F")
        top = 10
        x_text = self.l_margin
        logo = get_storage().get(t.logo_key) if t.logo_key else None
        if logo:
            try:
                self.image(logo, x=self.l_margin, y=top, h=18)
                x_text = self.l_margin + 22
            except Exception:  # noqa: BLE001 - a broken logo must not stop the document
                pass
        self.set_xy(x_text, top)
        self.set_font("Poppins", "B", 16)
        self.set_text_color(*self.brand)
        self.cell(0, 8, t.name, new_x="LMARGIN", new_y="NEXT")
        self.set_x(x_text)
        self.set_font("Poppins", "", 8.5)
        self.set_text_color(*SOFT)
        lines = [t.tagline, t.address, " · ".join(x for x in [display_phone(t.phone), t.email, t.website] if x)]
        if t.gstin:
            lines.append(f"GSTIN: {t.gstin}")
        for line in [x for x in lines if x]:
            self.set_x(x_text)
            self.cell(0, 4.2, line, new_x="LMARGIN", new_y="NEXT")
        self.ln(2)
        self.set_draw_color(*LINE)
        self.line(self.l_margin, self.get_y(), self.w - self.r_margin, self.get_y())
        self.ln(4)
        self.set_font("Poppins", "B", 13)
        self.set_text_color(*INK)
        self.cell(0, 7, self.doc_title, new_x="LMARGIN", new_y="NEXT")
        self.ln(1)

    def footer(self):
        self.set_y(-14)
        self.set_font("Poppins", "", 7.5)
        self.set_text_color(*SOFT)
        self.cell(0, 5, f"Made with EventFlow · Page {self.page_no()}/{{nb}}", align="C")

    # helpers -------------------------------------------------------------------------

    def kv(self, rows: list[tuple[str, str]], col: float = 38):
        for k, v in rows:
            self.set_font("Poppins", "", 9)
            self.set_text_color(*SOFT)
            self.cell(col, 5.5, k)
            self.set_font("Poppins", "I", 9.5)
            self.set_text_color(*INK)
            self.multi_cell(0, 5.5, v, new_x="LMARGIN", new_y="NEXT")

    def section(self, title: str):
        self.ln(3)
        self.set_font("Poppins", "B", 10.5)
        self.set_text_color(*self.brand)
        self.cell(0, 7, title, new_x="LMARGIN", new_y="NEXT")
        self.set_text_color(*INK)

    def table(self, head: list[str], rows: list[list[str]], widths: list[float], align: list[str], bold_rows: set[int] = frozenset()):
        self.set_font("Poppins", "B", 8.5)
        self.set_fill_color(*[int(c + (255 - c) * 0.88) for c in self.brand])
        self.set_text_color(*INK)
        for h, w, a in zip(head, widths, align, strict=True):
            self.cell(w, 7, h, border=0, align=a, fill=True)
        self.ln()
        for i, row in enumerate(rows):
            if self.will_page_break(6.5):
                self.add_page()
            self.set_font("Poppins", "B" if i in bold_rows else "", 8.8)
            for v, w, a in zip(row, widths, align, strict=True):
                self.cell(w, 6.5, v, border="B", align=a)
            self.ln()

    def total_line(self, label: str, value: str, big: bool = False, color=INK):
        self.set_font("Poppins", "B" if big else "", 11 if big else 9.5)
        self.set_text_color(*color)
        self.cell(self.w - self.l_margin - self.r_margin - 45, 7, label, align="R")
        self.cell(45, 7, value, align="R", new_x="LMARGIN", new_y="NEXT")
        self.set_text_color(*INK)

    def terms(self, lines: list[str]):
        self.section("Terms")
        self.set_font("Poppins", "", 8)
        self.set_text_color(*SOFT)
        for n, line in enumerate(lines, 1):
            self.multi_cell(0, 4.5, f"{n}. {line}", new_x="LMARGIN", new_y="NEXT")
        self.set_text_color(*INK)

    def signature(self):
        self.ln(10)
        self.set_font("Poppins", "", 9)
        self.cell(0, 5, f"For {self.tenant.name}", align="R", new_x="LMARGIN", new_y="NEXT")
        self.ln(10)
        self.set_text_color(*SOFT)
        self.cell(0, 5, "Authorised signatory", align="R", new_x="LMARGIN", new_y="NEXT")
        self.set_text_color(*INK)

    def render(self) -> bytes:
        self.alias_nb_pages()
        return bytes(self.output())


def _settings(t: Tenant) -> dict:
    return t.settings or {}


def _today(t: Tenant) -> date:
    return datetime.now(ZoneInfo(t.timezone)).date()


def _primary_phone(b: Booking) -> str:
    p = next((c for c in b.contacts if c.is_primary), None)
    return display_phone(p.phone) if p else ""


# ---------------------------------------------------------------- invoice


def invoice_pdf(t: Tenant, b: Booking, detail: BookingDetailOut, items: list[LineItem], payments: list[Payment], totals: Totals) -> bytes:
    pdf = VenuePDF(t, "TAX INVOICE" if _settings(t).get("gst_enabled") else "INVOICE")
    pdf.kv(
        [
            ("Invoice no.", b.invoice_no or "-"),
            ("Date", _d(_today(t))),
            ("Bill to", f"{b.customer_name}  {_primary_phone(b)}"),
            ("Booking", f"{b.title} ({b.ref})"),
            ("Dates", f"{_d(b.start_date)} – {_d(b.end_date)}" if b.start_date != b.end_date else _d(b.start_date)),
        ]
    )
    gst = bool(_settings(t).get("gst_enabled"))
    widths = [78, 22, 30, 16, 32] if gst else [94, 22, 30, 32]
    head = ["Item", "Qty", "Rate", "GST %", "Amount"] if gst else ["Item", "Qty", "Rate", "Amount"]
    align = ["L", "R", "R", "R", "R"] if gst else ["L", "R", "R", "R"]
    rows: list[list[str]] = []
    bold: set[int] = set()
    events = {e.id: e for e in detail.events}
    order = [(e.id, f"{e.title} · {_d(e.event_date)}") for e in detail.events] + [(None, "General")]
    for event_id, label in order:
        mine = [i for i in items if (i.event_id == event_id) or (event_id is None and i.event_id not in events)]
        if not mine:
            continue
        bold.add(len(rows))
        rows.append([label] + [""] * (len(head) - 1))
        for i in mine:
            qty = f"{i.quantity.normalize():f}" + (f" {i.unit}" if i.unit else "")
            row = [f"   {i.description}", qty, inr(i.unit_price)]
            if gst:
                row.append(f"{i.tax_rate.normalize():f}")
            row.append(inr(line_amount(i)))
            rows.append(row)
    pdf.section("Charges")
    pdf.table(head, rows, widths, align, bold)
    pdf.ln(2)
    pdf.total_line("Subtotal", inr(totals.subtotal))
    if gst:
        pdf.total_line("GST", inr(totals.tax_total))
    if totals.discount:
        pdf.total_line("Discount", "-" + inr(totals.discount))
    pdf.total_line("Total", inr(totals.total), big=True)
    pdf.total_line("Received", inr(totals.received), color=(34, 181, 115))
    pdf.total_line("Balance due", inr(totals.balance), big=True, color=(245, 165, 36) if totals.balance > 0 else INK)
    pdf.set_font("Poppins", "", 8.5)
    pdf.set_text_color(*SOFT)
    pdf.multi_cell(0, 5, f"Amount in words: {amount_in_words(totals.total)}", new_x="LMARGIN", new_y="NEXT")

    live = [p for p in payments if p.voided_at is None]
    if live:
        pdf.section("Payments received")
        pdf.table(
            ["Date", "Receipt", "Mode", "Amount"],
            [[_d(p.paid_on), p.receipt_no, METHOD.get(p.method, p.method) + (f" · {p.reference}" if p.reference else ""), ("-" if p.kind == "refund" else "") + inr(p.amount)] for p in live],
            [28, 50, 70, 30],
            ["L", "L", "L", "R"],
        )
    bank = _settings(t).get("bank_details")
    if bank:
        pdf.section("Pay to")
        pdf.set_font("Poppins", "", 9)
        pdf.multi_cell(0, 5, bank, new_x="LMARGIN", new_y="NEXT")
    pdf.terms(_settings(t).get("invoice_terms") or DEFAULT_TERMS)
    pdf.signature()
    return pdf.render()


# ---------------------------------------------------------------- receipt


def receipt_pdf(t: Tenant, b: Booking, p: Payment, balance_after: Decimal) -> bytes:
    title = "REFUND VOUCHER" if p.kind == "refund" else "PAYMENT RECEIPT"
    pdf = VenuePDF(t, title + (" (CANCELLED)" if p.voided_at else ""))
    pdf.kv(
        [
            ("Receipt no.", p.receipt_no),
            ("Date", _d(p.paid_on)),
            ("Received from" if p.kind != "refund" else "Paid to", f"{b.customer_name}  {_primary_phone(b)}"),
            ("For booking", f"{b.title} ({b.ref})"),
            ("Mode", METHOD.get(p.method, p.method) + (f" · Ref {p.reference}" if p.reference else "")),
            ("Type", p.kind.title()),
        ]
    )
    pdf.ln(4)
    pdf.set_fill_color(*[int(c + (255 - c) * 0.9) for c in pdf.brand])
    pdf.set_font("Poppins", "B", 20)
    pdf.set_text_color(*pdf.brand)
    pdf.cell(0, 16, inr(p.amount), align="C", fill=True, new_x="LMARGIN", new_y="NEXT")
    pdf.set_font("Poppins", "", 9)
    pdf.set_text_color(*SOFT)
    pdf.cell(0, 7, amount_in_words(p.amount), align="C", new_x="LMARGIN", new_y="NEXT")
    pdf.ln(2)
    pdf.set_text_color(*INK)
    pdf.total_line("Balance after this payment", inr(balance_after), big=True)
    if p.note:
        pdf.kv([("Note", p.note)])
    if p.voided_at:
        pdf.kv([("Cancelled", p.void_reason or "")])
    pdf.signature()
    return pdf.render()


# ---------------------------------------------------------------- confirmation letter


def confirmation_pdf(t: Tenant, b: Booking, detail: BookingDetailOut, totals: Totals | None) -> bytes:
    pdf = VenuePDF(t, "BOOKING CONFIRMATION" if b.status == "confirmed" else "BOOKING DETAILS (TENTATIVE)")
    pdf.kv([("Booking", b.ref), ("Date", _d(_today(t))), ("Customer", f"{b.customer_name}  {_primary_phone(b)}")])
    pdf.ln(3)
    pdf.set_font("Poppins", "", 9.5)
    if b.status == "confirmed":
        text = (
            f"Dear {b.customer_name}, thank you for choosing {t.name}. We are happy to confirm your booking "
            f"'{b.title}' as given below."
        )
    else:
        hold = f" until {_d(b.hold_until.astimezone(ZoneInfo(t.timezone)).date())}" if b.hold_until else ""
        text = f"Dear {b.customer_name}, these dates are held for you{hold}. The booking is confirmed once the advance is paid."
    pdf.multi_cell(0, 5.5, text, new_x="LMARGIN", new_y="NEXT")

    if detail.events:
        pdf.section("Events")
        pdf.table(
            ["Event", "Date", "Time", "Place", "Guests"],
            [
                [e.title, _d(e.event_date), f"{e.start_time.strftime('%I:%M %p')} – {e.end_time.strftime('%I:%M %p')}", ", ".join(s.name for s in e.spaces) or "-", str(e.guests or "-")]
                for e in detail.events
            ],
            [42, 28, 42, 50, 16],
            ["L", "L", "L", "L", "R"],
        )
    if detail.rooms:
        pdf.section("Rooms")
        pdf.table(
            ["Rooms", "Check-in", "Check-out", "Nights"],
            [[f"{r.rooms} × {r.space_name}", _d(r.check_in), _d(r.check_out), str(r.nights)] for r in detail.rooms],
            [60, 40, 40, 38],
            ["L", "L", "L", "R"],
        )
    if totals is not None:
        pdf.section("Payment")
        pdf.total_line("Total", inr(totals.total), big=True)
        pdf.total_line("Received", inr(totals.received), color=(34, 181, 115))
        pdf.total_line("Balance", inr(totals.balance), big=True)
    pdf.terms(_settings(t).get("invoice_terms") or DEFAULT_TERMS)
    pdf.signature()
    return pdf.render()

