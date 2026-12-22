"""Build Android launcher icons for HowWellSleep from icon-master-1536.png.

Outputs legacy square/round icons, adaptive background/foreground/monochrome
layers for every density, and two 512 px previews.
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

HERE = Path(__file__).resolve().parent
MASTER = HERE / "icon-master-1536.png"
RES = HERE.parent.parent / "app" / "src" / "main" / "res"

DENSITIES = {
    "mipmap-mdpi": 1.0,
    "mipmap-hdpi": 1.5,
    "mipmap-xhdpi": 2.0,
    "mipmap-xxhdpi": 3.0,
    "mipmap-xxxhdpi": 4.0,
}


def smooth_vertical(values: np.ndarray, sigma: float = 25.0) -> np.ndarray:
    size = int(sigma * 6) | 1
    coords = np.arange(size) - size // 2
    kernel = np.exp(-(coords**2) / (2 * sigma**2))
    kernel /= kernel.sum()
    pad = size // 2
    return np.stack(
        [
            np.convolve(np.pad(values[:, c], (pad, pad), mode="edge"), kernel, "valid")
            for c in range(3)
        ],
        axis=1,
    )


def rebuild_background(rgb: np.ndarray) -> np.ndarray:
    """Reconstruct the clean dark backdrop from the outer margins of the master."""
    height, width, _ = rgb.shape
    left = smooth_vertical(np.median(rgb[:, :110, :], axis=1))
    right = smooth_vertical(np.median(rgb[:, width - 110 :, :], axis=1))
    t = np.linspace(0.0, 1.0, width)[None, :, None]
    bg = left[:, None, :] * (1.0 - t) + right[:, None, :] * t
    bg_img = Image.fromarray(np.clip(bg, 0, 255).astype(np.uint8)).filter(
        ImageFilter.GaussianBlur(15)
    )
    return np.asarray(bg_img).astype(np.float32)


def smoothstep(edge0: float, edge1: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - edge0) / (edge1 - edge0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def circular_preview(master: Image.Image, size: int) -> Image.Image:
    """High quality circular crop using a 4x supersampled mask."""
    scale = 4
    big = size * scale
    mask = Image.new("L", (big, big), 0)
    yy, xx = np.mgrid[0:big, 0:big]
    r = np.sqrt((xx - (big - 1) / 2) ** 2 + (yy - (big - 1) / 2) ** 2)
    alpha = np.clip(big / 2 - 0.5 - r, 0.0, 1.0)
    mask = Image.fromarray((alpha * 255).astype(np.uint8)).resize(
        (size, size), Image.Resampling.LANCZOS
    )
    out = master.resize((size, size), Image.Resampling.LANCZOS).convert("RGBA")
    out.putalpha(mask)
    return out


def main() -> None:
    master = Image.open(MASTER).convert("RGB")
    width, height = master.size
    rgb = np.asarray(master).astype(np.float32)
    bg_recon = rebuild_background(rgb)
    bg_image = Image.fromarray(np.clip(bg_recon, 0, 255).astype(np.uint8))

    # Build a monochrome silhouette for Android 13+ themed icons.
    lum = rgb.max(axis=2)
    bg_lum = bg_recon.max(axis=2)
    delta = np.clip(lum - bg_lum, 0, 255)
    mono_mask = np.clip((delta - 13.0) / 32.0, 0.0, 1.0)
    mono_mask = np.asarray(
        Image.fromarray((mono_mask * 255).astype(np.uint8)).filter(
            ImageFilter.GaussianBlur(0.8)
        )
    ).astype(np.float32) / 255.0
    mono_mask = np.clip((mono_mask - 0.18) / 0.62, 0.0, 1.0)
    mono_alpha = Image.fromarray((mono_mask * 255).astype(np.uint8))
    mono_white = Image.new("RGBA", (width, height), (255, 255, 255, 0))
    mono_white.putalpha(mono_alpha)

    # Save store / README preview images.
    master.resize((512, 512), Image.Resampling.LANCZOS).save(
        HERE / "icon-preview-512.png", optimize=True
    )
    circular_preview(master, 512).save(
        HERE / "icon-round-preview-512.png", optimize=True
    )

    # Adaptive icon geometry: 108 dp canvas, 82 dp artwork with a feathered
    # circular mask (33 dp fully opaque, 41 dp transparent). The glass artwork
    # stays inside the 66 dp safe zone, while the background extends seamlessly.
    artwork_dp = 82.0
    safe_radius_dp = 33.0
    fade_radius_dp = 41.0

    for folder, factor in DENSITIES.items():
        target = RES / folder
        target.mkdir(parents=True, exist_ok=True)

        # Legacy launcher icon (full square) and round icon.
        legacy_size = int(round(48 * factor))
        master.resize((legacy_size, legacy_size), Image.Resampling.LANCZOS).convert(
            "RGBA"
        ).save(target / "ic_launcher.png", optimize=True)
        circular_preview(master, legacy_size).save(
            target / "ic_launcher_round.png", optimize=True
        )

        # Adaptive icon canvas at 108 dp.
        canvas = int(round(108 * factor))
        inner = int(round(artwork_dp * factor))

        # Background: reconstructed backdrop aligned with the foreground artwork,
        # with edge clamping to fill the remaining 108 dp canvas seamlessly.
        bg_small = np.asarray(
            bg_image.resize((inner, inner), Image.Resampling.LANCZOS)
        )
        offset = (canvas - inner) // 2
        bg_canvas = np.zeros((canvas, canvas, 3), dtype=np.uint8)
        bg_canvas[offset : offset + inner, offset : offset + inner] = bg_small
        if offset > 0:
            bg_canvas[:offset, offset : offset + inner] = bg_small[0:1, :, :]
            bottom = offset + inner
            bg_canvas[bottom:, offset : offset + inner] = bg_small[-1:, :, :]
            bg_canvas[:, :offset] = bg_canvas[:, offset : offset + 1]
            bg_canvas[:, offset + inner :] = bg_canvas[:, offset + inner - 1 : offset + inner]
        # Fill any one-pixel rounding gap bottom/right.
        bg_canvas[offset + inner :, :] = bg_canvas[
            offset + inner - 1 : offset + inner, :
        ]
        bg_canvas[:, offset + inner :] = bg_canvas[
            :, offset + inner - 1 : offset + inner
        ]
        Image.fromarray(bg_canvas, "RGB").save(
            target / "ic_launcher_background.png", optimize=True
        )

        # Foreground: master RGB resized to 82 dp, masked to a 66 dp safe circle
        # with a soft outer vignette so it melts into the backdrop.
        fg_rgb = np.asarray(master.resize((inner, inner), Image.Resampling.LANCZOS))
        fg_canvas = np.zeros((canvas, canvas, 4), dtype=np.uint8)
        yy, xx = np.mgrid[0:canvas, 0:canvas]
        radius = np.sqrt(
            (xx + 0.5 - canvas / 2.0) ** 2 + (yy + 0.5 - canvas / 2.0) ** 2
        ) / factor
        alpha = 1.0 - smoothstep(safe_radius_dp, fade_radius_dp, radius)
        alpha_img = Image.fromarray((alpha * 255).astype(np.uint8)).resize(
            (canvas, canvas), Image.Resampling.LANCZOS
        )
        # inner square is centered; mask cuts its boundary completely.
        fg_canvas[offset : offset + inner, offset : offset + inner, :3] = fg_rgb
        # Recompute mask aligned to canvas, with the artwork pasted at offset.
        mask_full = np.zeros((canvas, canvas), dtype=np.uint8)
        sub_y = yy[offset : offset + inner, offset : offset + inner]
        sub_x = xx[offset : offset + inner, offset : offset + inner]
        sub_r = np.sqrt(
            (sub_x + 0.5 - canvas / 2.0) ** 2 + (sub_y + 0.5 - canvas / 2.0) ** 2
        ) / factor
        sub_alpha = 1.0 - smoothstep(safe_radius_dp, fade_radius_dp, sub_r)
        mask_full[offset : offset + inner, offset : offset + inner] = (
            sub_alpha * 255
        ).astype(np.uint8)
        fg_canvas[:, :, 3] = mask_full
        Image.fromarray(fg_canvas, "RGBA").save(
            target / "ic_launcher_foreground.png", optimize=True
        )

        # Monochrome layer for themed icons (white silhouette on transparency).
        mono_canvas = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
        mono_scaled = mono_white.resize((inner, inner), Image.Resampling.LANCZOS)
        mono_canvas.alpha_composite(mono_scaled, (offset, offset))
        # Apply the same safe-circle mask to keep themed content in bounds.
        mono_alpha_arr = np.asarray(mono_canvas.getchannel("A")).astype(np.float32)
        mono_alpha_arr *= mask_full.astype(np.float32) / 255.0
        mono_canvas.putalpha(
            Image.fromarray(np.clip(mono_alpha_arr, 0, 255).astype(np.uint8))
        )
        mono_canvas.save(target / "ic_launcher_monochrome.png", optimize=True)

    print("Icons rebuilt from", MASTER)


if __name__ == "__main__":
    main()