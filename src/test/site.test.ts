import { describe, expect, it } from "vitest";
import { formatINR, isIndianPhone } from "@/lib/site";

describe("Indian formats", () => {
  it("formats rupees in lakhs", () => {
    expect(formatINR(1850000)).toBe("₹18,50,000");
  });
  it("accepts Indian mobile numbers", () => {
    expect(isIndianPhone("98765 43210")).toBe(true);
    expect(isIndianPhone("+91 98765-43210")).toBe(true);
  });
  it("rejects non-Indian numbers", () => {
    expect(isIndianPhone("12345 67890")).toBe(false);
    expect(isIndianPhone("98765")).toBe(false);
  });
});
