"""Generate the original cockpit sky from seeded spherical noise and synthetic stars."""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image


WIDTH, HEIGHT = 4096, 2048
PIXELS_PER_RADIAN = HEIGHT / np.pi
DEFAULT_OUTPUT = (
    Path(__file__).resolve().parents[1]
    / "app/src/main/res/drawable-nodpi/cockpit_starfield.jpg"
)


def sample_cloud(field, x, y, z):
    """Sample a 3D noise volume so the longitude seam and poles share the same sky."""
    coordinates = [(axis * 0.45 + 0.5) * (len(field) - 1) for axis in (x, y, z)]
    i, j, k = [axis.astype(np.int32) for axis in coordinates]
    u, v, w = [axis - index for axis, index in zip(coordinates, (i, j, k))]
    u, v, w = [t * t * (3 - 2 * t) for t in (u, v, w)]
    front = (1 - u) * field[i, j, k] + u * field[i + 1, j, k]
    front *= 1 - v
    front += v * ((1 - u) * field[i, j + 1, k] + u * field[i + 1, j + 1, k])
    back = (1 - u) * field[i, j, k + 1] + u * field[i + 1, j, k + 1]
    back *= 1 - v
    back += v * ((1 - u) * field[i, j + 1, k + 1] + u * field[i + 1, j + 1, k + 1])
    return (1 - w) * front + w * back


def paint_clouds(sky, rng):
    longitude = ((np.arange(WIDTH) + 0.5) / WIDTH - 0.5) * 2 * np.pi
    fields = [rng.random((size,) * 3, dtype=np.float32) for size in (10, 23, 52, 104)]
    for start in range(0, HEIGHT, 64):
        rows = np.arange(start, min(start + 64, HEIGHT))
        latitude = (0.5 - (rows + 0.5) / HEIGHT)[:, None] * np.pi
        x = np.cos(latitude) * np.cos(longitude)
        y = np.sin(latitude)
        z = np.cos(latitude) * np.sin(longitude)

        # Incline the luminous band relative to the cockpit horizon.
        elevation = 0.45 * x + 0.86 * y - 0.24 * z
        broad = sample_cloud(fields[0], x, y, z)
        clouds = sample_cloud(fields[1], x, y, z)
        detail = sample_cloud(fields[2], x, y, z)
        dust = sample_cloud(fields[3], x, y, z)
        band = np.exp(-((elevation + 0.055 * (clouds - 0.5)) / 0.235) ** 2)
        core = np.exp(-(elevation / 0.09) ** 2) * (0.55 + 0.45 * x)
        mottling = (0.32 * broad + 0.32 * clouds + 0.22 * detail + 0.14 * dust) ** 2
        rift = 1 - 0.67 * core * np.clip((clouds + 0.35 * detail - 0.47) * 2, 0, 1)
        light = band * rift * mottling
        sky[rows] = 0.65 + broad[..., None] * np.array([2.4, 3.0, 5.0])
        sky[rows] += light[..., None] * np.array([38.0, 43.0, 55.0])
        sky[rows] += (core * rift * mottling)[..., None] * np.array([40.0, 28.0, 14.0])


def paint_stars(sky, rng):
    star_count = 34_000
    # Uniform solid-angle sampling, with color and intensity derived independently.
    longitudes = rng.uniform(-np.pi, np.pi, star_count)
    latitudes = np.arcsin(rng.uniform(-1, 1, star_count))
    intensity = 9 + 233 * rng.random(star_count) ** 6.7
    temperature = rng.uniform(-1, 1, star_count)
    rows = (0.5 - latitudes / np.pi) * HEIGHT - 0.5
    columns = (longitudes / (2 * np.pi) + 0.5) * WIDTH - 0.5
    cosines = np.cos(latitudes)
    sines = np.sin(latitudes)
    longitude_grid = (np.arange(WIDTH) + 0.5) / PIXELS_PER_RADIAN - np.pi
    latitude_grid = np.pi / 2 - (np.arange(HEIGHT) + 0.5) / PIXELS_PER_RADIAN

    for index, power in enumerate(intensity):
        row, column = rows[index], columns[index]
        sigma = 0.53 + 0.64 * power / 242
        reach = 3.3 * sigma
        latitude_indices = np.arange(max(0, int(np.floor(row - reach))), min(HEIGHT, int(row + reach) + 1))
        # Use angular distance on the sphere, including where a star crosses a pole or the seam.
        cosine = cosines[index]
        if cosine <= 2 * reach / PIXELS_PER_RADIAN:
            longitude_indices = np.arange(WIDTH)
        else:
            span = int(np.ceil(2 * reach / cosine))
            longitude_indices = np.arange(int(column) - span, int(column) + span + 1) % WIDTH
        lat = latitude_grid[latitude_indices, None]
        lon = longitude_grid[longitude_indices]
        dot = np.sin(lat) * sines[index] + np.cos(lat) * cosine * np.cos(lon - longitudes[index])
        angular_distance_squared = np.maximum(0, 2 * (1 - dot))
        glow = power * np.exp(-0.5 * angular_distance_squared * (PIXELS_PER_RADIAN / sigma) ** 2)
        warmth = temperature[index]
        rgb = (1 - max(0, -warmth) * 0.24, 1 - abs(warmth) * 0.12, 1 - max(0, warmth) * 0.33)
        sky[np.ix_(latitude_indices, longitude_indices)] += glow[..., None] * rgb


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    args = parser.parse_args()

    rng = np.random.default_rng(11026)
    sky = np.empty((HEIGHT, WIDTH, 3), dtype=np.float32)
    paint_clouds(sky, rng)
    paint_stars(sky, rng)
    pixels = np.rint(np.clip(sky, 0, 255)).astype(np.uint8)
    Image.fromarray(pixels).save(args.output, quality=96, subsampling=0, optimize=True)
    print(f"{args.output} ({WIDTH} x {HEIGHT})")


if __name__ == "__main__":
    main()
