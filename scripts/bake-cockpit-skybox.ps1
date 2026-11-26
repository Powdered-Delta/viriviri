param(
  [string]$SourcePath = (Join-Path $PSScriptRoot '../app/scenes/CockpitBackdrop/assets/CockpitBackdrop.jpg'),
  [string]$OutputPath = (Join-Path $env:TEMP 'cockpit_starfield_legacy.jpg')
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
Add-Type -TypeDefinition @"
using System;

public static class CockpitPanorama
{
    private const double InnerCap = 20 * Math.PI / 180;
    private const double OuterCap = 38 * Math.PI / 180;

    public static void SoftenPoles(byte[] pixels, int width, int height, int stride)
    {
        var source = (byte[])pixels.Clone();
        for (int row = 0; row < height; row++)
        {
            double latitude = Math.PI * (0.5 - (row + 0.5) / height);
            double poleDistance = Math.PI / 2 - Math.Abs(latitude);
            if (poleDistance >= OuterCap) continue;

            double t = Math.Min(1, (OuterCap - poleDistance) / (OuterCap - InnerCap));
            double blend = t * t * (3 - 2 * t);
            double horizontal = Math.Cos(latitude);
            double vertical = Math.Abs(Math.Sin(latitude));

            // Use low-latitude star fields away from the planet. A spherical rotation preserves
            // their angular proportions when sampled from around either pole.
            double equatorU = latitude > 0 ? 0.18 : 0.17;
            for (int col = 0; col < width; col++)
            {
                double longitude = 2 * Math.PI * ((col + 0.5) / width - 0.5) + Math.PI / 4;
                double sampleLongitude = Math.Atan2(horizontal * Math.Cos(longitude), vertical);
                double sampleLatitude = Math.Asin(horizontal * Math.Sin(longitude));
                double sampleX = width * (equatorU + sampleLongitude / (2 * Math.PI)) - 0.5;
                double sampleY = height * (0.5 - sampleLatitude / Math.PI) - 0.5;
                int offset = stride * row + 3 * col;
                for (int channel = 0; channel < 3; channel++)
                {
                    double old = source[offset + channel];
                    double rotated = Bilinear(source, sampleX, sampleY, stride, channel);
                    pixels[offset + channel] = (byte)Math.Round(old + (rotated - old) * blend);
                }
            }
        }
    }

    private static double Bilinear(byte[] source, double x, double y, int stride, int channel)
    {
        // The rotated patches stay within the image and away from both longitude and latitude seams.
        int left = (int)x;
        int top = (int)y;
        double tx = x - left;
        double ty = y - top;
        int offset = stride * top + 3 * left + channel;
        double upper = source[offset] * (1 - tx) + source[offset + 3] * tx;
        double lower = source[offset + stride] * (1 - tx) + source[offset + stride + 3] * tx;
        return upper * (1 - ty) + lower * ty;
    }
}
"@

$sourceFile = [System.IO.Path]::GetFullPath($SourcePath)
$outputFile = [System.IO.Path]::GetFullPath($OutputPath)
if ($sourceFile -eq $outputFile) { throw 'Source and output must be separate files.' }

$panorama = [System.Drawing.Bitmap]::new($sourceFile)
try {
  if ($panorama.Width -ne 2 * $panorama.Height -or $panorama.Height -lt 16) { throw 'Expected a 2:1 equirectangular source.' }
  $format = [System.Drawing.Imaging.PixelFormat]::Format24bppRgb
  $rect = [System.Drawing.Rectangle]::new(0, 0, $panorama.Width, $panorama.Height)
  $raster = $panorama.Clone($rect, $format)
  try {
    $locked = $raster.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadWrite, $format)
    try {
      if ($locked.Stride -lt 3 * $raster.Width) { throw 'Expected a top-down 24-bit raster.' }
      $pixels = [byte[]]::new($raster.Height * $locked.Stride)
      [System.Runtime.InteropServices.Marshal]::Copy($locked.Scan0, $pixels, 0, $pixels.Length)
      [CockpitPanorama]::SoftenPoles($pixels, $raster.Width, $raster.Height, $locked.Stride)
      [System.Runtime.InteropServices.Marshal]::Copy($pixels, 0, $locked.Scan0, $pixels.Length)
    } finally {
      $raster.UnlockBits($locked)
    }
    $jpeg = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() |
        Where-Object MimeType -eq 'image/jpeg'
    $options = [System.Drawing.Imaging.EncoderParameters]::new(1)
    try {
      $options.Param[0] = [System.Drawing.Imaging.EncoderParameter]::new(
          [System.Drawing.Imaging.Encoder]::Quality, [long]98)
      $raster.Save($outputFile, $jpeg, $options)
    } finally {
      $options.Dispose()
    }
  } finally {
    $raster.Dispose()
  }
} finally {
  $panorama.Dispose()
}
