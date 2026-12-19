import { useState, type ImgHTMLAttributes } from "react";
import { prefersReducedMotion } from "@/utils/motion";

type GalleryImageProps = ImgHTMLAttributes<HTMLImageElement> & { src: string; alt: string };

// Giữ ảnh đã tải trong khung cho đến khi ảnh người dùng vừa chọn hiển thị được.
export function GalleryImage({ src, alt, onLoad, onError, ...props }: GalleryImageProps) {
  const [shown, setShown] = useState<string>();
  const switching = shown && shown !== src;

  return (
    <div className="hf-gallery-frame">
      {switching && <img key={shown} src={shown} className={props.className} alt="" aria-hidden="true" />}
      <img
        {...props}
        key={src}
        src={src}
        alt={alt}
        onLoad={(event) => {
          onLoad?.(event);
          const image = event.currentTarget;
          if (!switching || prefersReducedMotion() || !image.animate) {
            setShown(src);
            return;
          }
          const fade = image.animate([{ opacity: 0 }, { opacity: 1 }], {
            duration: 230, easing: "ease-out",
          });
          // Bấm liên tục có thể đã thay ảnh này trước khi chuyển cảnh xong.
          fade.onfinish = () => {
            if (image.isConnected) setShown(src);
          };
        }}
        onError={(event) => {
          setShown(undefined);
          onError?.(event);
        }}
      />
    </div>
  );
}
