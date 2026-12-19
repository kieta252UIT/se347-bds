import type { DonViGiaApi, LoaiGiaoDichApi } from "@/types/listing";

export const priceUnits: Record<LoaiGiaoDichApi, DonViGiaApi[]> = {
  ban: ["vnd_tong", "vnd_m2"],
  cho_thue: ["vnd_ngay", "vnd_thang", "vnd_nam", "vnd_m2_ngay", "vnd_m2_thang"],
};

export type PriceScale = "vnd" | "million" | "billion";

// Dịch dấu thập phân bằng chuỗi để giữ giá lẻ khi nộp lại tin.
export function priceInVnd(input: string, scale: PriceScale): string | null {
  if (!/^\d+(?:\.\d+)?$/.test(input) || !/[1-9]/.test(input)) return null;
  const [whole, fraction = ""] = input.split(".");
  const places = { vnd: 0, million: 6, billion: 9 }[scale];
  const integer = (whole + fraction.slice(0, places).padEnd(places, "0")).replace(/^0+(?=\d)/, "");
  const rest = fraction.slice(places);
  return rest ? `${integer}.${rest}` : integer;
}
