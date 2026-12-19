import { useEffect, useMemo, useRef, useState } from "react";
import * as L from "leaflet";
import { mapMotionOptions } from "@/utils/motion";
import "leaflet/dist/leaflet.css";
import type { PropertyItem } from "./PropertyCard";

interface Pin {
  position: L.LatLngTuple;
  listings: PropertyItem[];
}

function groupPins(items: PropertyItem[]) {
  const pins = new Map<string, Pin>();
  for (const item of items) {
    const { lat, lng } = item;
    if (lat == null || lng == null || !Number.isFinite(lat) || !Number.isFinite(lng)
      || Math.abs(lat) > 90 || Math.abs(lng) > 180) continue;
    const key = `${lat},${lng}`;
    const pin = pins.get(key);
    if (pin) pin.listings.push(item);
    else pins.set(key, { position: [lat, lng], listings: [item] });
  }
  return [...pins.values()];
}

export default function SearchResultsMap({ items }: { items: PropertyItem[] }) {
  const container = useRef<HTMLDivElement>(null);
  const pins = useMemo(() => groupPins(items), [items]);
  const [tileError, setTileError] = useState(false);

  useEffect(() => {
    const element = container.current;
    if (!element || !pins.length) return;
    const map = L.map(element, { scrollWheelZoom: false, ...mapMotionOptions() });
    setTileError(false);
    const tiles = L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
      maxZoom: 19,
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
    }).addTo(map);
    tiles.on("tileerror", () => setTileError(true));

    for (const { position, listings } of pins) {
      const label = document.createElement("span");
      label.textContent = listings.length === 1 ? listings[0].price : `${listings.length} tin`;
      const links = document.createElement("div");
      links.className = "sp-pin-listings";
      for (const item of listings) {
        const link = document.createElement("a");
        link.href = `/tin-dang/${encodeURIComponent(item.id)}`;
        link.textContent = `${item.title} · ${item.price}`;
        links.append(link);
      }
      L.marker(position, {
        title: listings.length === 1 ? listings[0].title : label.textContent,
        icon: L.divIcon({ className: "sp-map-marker", html: label, iconSize: [0, 0] }),
        riseOnHover: true,
      }).addTo(map).bindPopup(links, { offset: [0, -30], maxHeight: 180 });
    }
    map.fitBounds(pins.map((pin) => pin.position), { padding: [90, 48], maxZoom: 16 });
    const observer = new ResizeObserver(() => map.invalidateSize());
    observer.observe(element);
    return () => {
      observer.disconnect();
      tiles.off("tileerror");
      map.remove();
    };
  }, [pins]);

  if (!pins.length) return <p role="status">Không có vị trí tin đăng để hiển thị trong vùng này.</p>;
  return (
    <>
      <div className="sp-map-canvas" ref={container} />
      <p role="status">
        {tileError ? "Không tải được một phần bản đồ nền. " : ""}
        Chọn ghim để xem tin đăng tại vị trí đó.
      </p>
    </>
  );
}
