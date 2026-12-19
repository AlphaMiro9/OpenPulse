# OpenPulse – erzeugt alle App-Icons aus einer einzigen Vektor-Beschreibung des Logos.
# Aufruf (aus dem Projektordner):  powershell -ExecutionPolicy Bypass -File tools\icons\generate-icons.ps1
# Läuft mit Windows PowerShell 5.1 (System.Drawing), keine weiteren Werkzeuge nötig.

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System; using System.Drawing; using System.Drawing.Imaging;
public static class PulseImg {
    public static Bitmap Copy(Bitmap src) {
        var b = new Bitmap(src.Width, src.Height, PixelFormat.Format32bppArgb);
        using (var g = Graphics.FromImage(b)) g.DrawImage(src, 0, 0, src.Width, src.Height);
        return b;
    }
    public static Bitmap Crop(Bitmap src, int x, int y, int w, int h) {
        var b = new Bitmap(w, h, PixelFormat.Format32bppArgb);
        using (var g = Graphics.FromImage(b)) g.DrawImage(src, new Rectangle(0, 0, w, h), new Rectangle(x, y, w, h), GraphicsUnit.Pixel);
        return b;
    }
    // Dunkle Pixel werden durchsichtig; Farbe wird so zurückgerechnet, dass sie auf Schwarz gleich aussieht.
    public static void LumaToAlpha(Bitmap b, int floor) {
        for (int y = 0; y < b.Height; y++) for (int x = 0; x < b.Width; x++) {
            Color c = b.GetPixel(x, y);
            int m = Math.Max(c.R, Math.Max(c.G, c.B));
            int a = Math.Max(0, Math.Min(255, (m - floor) * 255 / (255 - floor)));
            if (a == 0) { b.SetPixel(x, y, Color.Transparent); continue; }
            double k = 255.0 / Math.Max(m, 1);
            b.SetPixel(x, y, Color.FromArgb(a, (int)Math.Min(255, c.R * k), (int)Math.Min(255, c.G * k), (int)Math.Min(255, c.B * k)));
        }
    }
    // Weiße Flächen (Play-Dreieck) einfärben, damit sie auf hellem Grund sichtbar bleiben.
    public static void TintWhite(Bitmap b) {
        for (int y = 0; y < b.Height; y++) for (int x = 0; x < b.Width; x++) {
            Color c = b.GetPixel(x, y);
            int lo = Math.Min(c.R, Math.Min(c.G, c.B));
            if (c.A > 0 && lo > 150) { double t = (lo - 150) / 105.0; b.SetPixel(x, y, Color.FromArgb(c.A, (int)(c.R + (200 - c.R) * t), (int)(c.G + (20 - c.G) * t), (int)(c.B + (150 - c.B) * t))); }
        }
    }
    // Nur die Form behalten, alles weiß (für einfarbige Varianten).
    public static void ToWhite(Bitmap b) {
        for (int y = 0; y < b.Height; y++) for (int x = 0; x < b.Width; x++) { Color c = b.GetPixel(x, y); if (c.A > 0) b.SetPixel(x, y, Color.FromArgb(c.A, 255, 255, 255)); }
    }
    // Alles außerhalb des Leuchtrahmens durchsichtig machen: vom Bildrand aus füllen, bis der helle
    // Rahmen kommt. Der Rahmen selbst bleibt unverändert, nur sein dunkler Kantenübergang wird zu
    // Deckkraft, damit die Rundung auf jedem Hintergrund weich ist.
    public static void ClearOutside(Bitmap b, int floor, int edge) {
        int w = b.Width, h = b.Height;
        var seen = new bool[w * h]; var todo = new System.Collections.Generic.Stack<int>();
        for (int x = 0; x < w; x++) { todo.Push(x); todo.Push((h - 1) * w + x); }
        for (int y = 0; y < h; y++) { todo.Push(y * w); todo.Push(y * w + w - 1); }
        while (todo.Count > 0) {
            int i = todo.Pop(); if (seen[i]) continue; seen[i] = true;
            int x = i % w, y = i / w;
            Color c = b.GetPixel(x, y);
            int m = Math.Max(c.R, Math.Max(c.G, c.B));
            if (m >= edge) continue;
            if (m <= floor) b.SetPixel(x, y, Color.Transparent);
            else {
                double k = (double)edge / m;
                b.SetPixel(x, y, Color.FromArgb((m - floor) * 255 / (edge - floor), (int)Math.Min(255, c.R * k), (int)Math.Min(255, c.G * k), (int)Math.Min(255, c.B * k)));
            }
            if (x > 0) todo.Push(i - 1); if (x < w - 1) todo.Push(i + 1);
            if (y > 0) todo.Push(i - w); if (y < h - 1) todo.Push(i + w);
        }
    }
    // Rechteck ganz durchsichtig machen.
    public static void Clear(Bitmap b, int x0, int y0, int w, int h) {
        for (int y = y0; y < Math.Min(b.Height, y0 + h); y++) for (int x = x0; x < Math.Min(b.Width, x0 + w); x++) b.SetPixel(x, y, Color.Transparent);
    }
    // Kachel des App-Icons: schwarz, mittig, rundum gleich dicker Leuchtrahmen in den Farben des
    // Originals. Im Original ist der Rahmen oben und unten so dünn, dass er in der Taskleiste verschwindet.
    static double Mix(double a, double b, double t) { return a + (b - a) * t; }
    public static Bitmap Tile(int size) {
        var b = new Bitmap(size, size, PixelFormat.Format32bppArgb);
        double m = Math.Round(size * 0.02), w = size - 2 * m, r = w * 0.25, rim = Math.Max(1.4, size * 0.02), glow = size * 0.055;
        double cx = size / 2.0, half = w / 2 - r; const int N = 4;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            double R = 0, G = 0, B = 0, A = 0;
            for (int sy = 0; sy < N; sy++) for (int sx = 0; sx < N; sx++) {
                double px = x + (sx + 0.5) / N, py = y + (sy + 0.5) / N;
                double qx = Math.Abs(px - cx) - half, qy = Math.Abs(py - cx) - half;
                double ox = Math.Max(qx, 0), oy = Math.Max(qy, 0);
                double d = r - Math.Sqrt(ox * ox + oy * oy) - Math.Min(Math.Max(qx, qy), 0);
                if (d < 0) continue;
                double t = (px - m) / w;
                double cr, cg, cb;
                if (t < 0.5) { double u = t * 2; cr = Mix(255, 225, u); cg = Mix(22, 0, u); cb = Mix(34, 140, u); }
                else { double u = t * 2 - 1; cr = Mix(225, 112, u); cg = Mix(0, 14, u); cb = Mix(140, 255, u); }
                // An den Rundungen leuchtet es wie im Original etwas stärker nach innen.
                double corner = r > 0 ? Math.Min(1, 2 * Math.Min(ox, oy) / r) : 0;
                double g = d - rim;
                double v = g <= 0 ? 1 : Mix(0.34, 0.62, corner) * Math.Exp(-g * g / (glow * glow * Mix(0.5, 1.3, corner)));
                R += cr * v; G += cg * v; B += cb * v; A += 1;
            }
            if (A == 0) continue;
            b.SetPixel(x, y, Color.FromArgb((int)Math.Round(255 * A / (N * N)), (int)(R / A), (int)(G / A), (int)(B / A)));
        }
        return b;
    }
    // Pixel-Logo, von Hand gesetzt: Balken, Ring und Play-Dreieck auf einem Raster von 29 x 13 Kästchen.
    static readonly string[] Art = {
        "...........#######...........",
        ".........##.......##.........",
        "....#...#...........#...#....",
        "....#..#....oo.......#..#....",
        "..#.#..#....oooo.....#..#.#..",
        "..#.#.#.....oooooo....#.#.#..",
        "#.#.#.#.....oooooooo..#.#.#.#",
        "..#.#.#.....oooooo....#.#.#..",
        "..#.#..#....oooo.....#..#.#..",
        "....#..#....oo.......#..#....",
        "....#...#...........#...#....",
        ".........##.......##.........",
        "...........#######..........." };
    public static Bitmap PixelSymbol(int cell) {
        int w = Art[0].Length, h = Art.Length; var b = new Bitmap(w * cell, h * cell, PixelFormat.Format32bppArgb);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            char c = Art[y][x]; if (c == '.') continue;
            double t = x / (double)(w - 1); Color col = Color.White;
            if (c == '#') col = t < 0.5 ? Color.FromArgb(255, (int)Mix(255, 232, t * 2), (int)Mix(30, 18, t * 2), (int)Mix(60, 122, t * 2)) : Color.FromArgb(255, (int)Mix(232, 124, t * 2 - 1), (int)Mix(18, 58, t * 2 - 1), (int)Mix(122, 255, t * 2 - 1));
            for (int py = 0; py < cell; py++) for (int px = 0; px < cell; px++) b.SetPixel(x * cell + px, y * cell + py, col);
        }
        return b;
    }
    // Rechteck weich zu Schwarz ausblenden (Rand: feather Pixel Übergang).
    public static void Erase(Bitmap b, int x0, int y0, int w, int h, int feather) {
        for (int y = Math.Max(0, y0 - feather); y < Math.Min(b.Height, y0 + h + feather); y++)
        for (int x = Math.Max(0, x0 - feather); x < Math.Min(b.Width, x0 + w + feather); x++) {
            double dx = Math.Max(Math.Max(x0 - x, x - (x0 + w)), 0), dy = Math.Max(Math.Max(y0 - y, y - (y0 + h)), 0);
            double d = Math.Sqrt(dx * dx + dy * dy);
            double t = d >= feather ? 0 : 1 - d / feather; t = t * t * (3 - 2 * t);
            Color c = b.GetPixel(x, y);
            b.SetPixel(x, y, Color.FromArgb(c.A, (int)(c.R * (1 - t)), (int)(c.G * (1 - t)), (int)(c.B * (1 - t))));
        }
    }
}
'@
Add-Type -ReferencedAssemblies System.Drawing -Path (Join-Path $PSScriptRoot 'LiquidGlass.cs')
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')

# ---------------------------------------------------------------- Farben
$Red     = [Drawing.Color]::FromArgb(255, 255, 30, 60)
$Magenta = [Drawing.Color]::FromArgb(255, 232, 18, 122)
$Purple  = [Drawing.Color]::FromArgb(255, 124, 58, 237)
$Ink     = [Drawing.Color]::FromArgb(255, 9, 6, 14)

function New-Gradient([float]$x0, [float]$x1, [float]$y) {
    $b = New-Object Drawing.Drawing2D.LinearGradientBrush ([Drawing.PointF]::new($x0, $y)), ([Drawing.PointF]::new($x1, $y)), $Red, $Purple
    $blend = New-Object Drawing.Drawing2D.ColorBlend 3
    $blend.Colors = @($Red, $Magenta, $Purple)
    $blend.Positions = @([float]0, [float]0.5, [float]1)
    $b.InterpolationColors = $blend
    return $b
}

# ---------------------------------------------------------------- Logo-Geometrie
# Lokales Koordinatensystem: Mitte (0,0), Breite ca. 920 Einheiten.
$BarsX = @(-440, -400, -360, -320, -280, -240)
$BarsH = @(60, 130, 210, 150, 260, 110)

# Punkte einer gedrehten Ellipse (Mittelpunkt cx,cy; Halbachsen rx,ry; Drehung rot°) von a0 bis a1 (Grad).
function Get-ArcPoints([double]$cx, [double]$cy, [double]$rx, [double]$ry, [double]$rot, [double]$a0, [double]$a1, [int]$steps = 90) {
    $r = $rot * [Math]::PI / 180
    $pts = @()
    for ($i = 0; $i -le $steps; $i++) {
        $t = ($a0 + ($a1 - $a0) * $i / $steps) * [Math]::PI / 180
        $x = $rx * [Math]::Cos($t); $y = $ry * [Math]::Sin($t)
        $pts += , @(($cx + $x * [Math]::Cos($r) - $y * [Math]::Sin($r)), ($cy + $x * [Math]::Sin($r) + $y * [Math]::Cos($r)))
    }
    return , $pts
}
$Ring = Get-ArcPoints 10 10 215 158 (-10) 205 495
$Tail = Get-ArcPoints 95 (-5) 335 225 (-10) 212 330
$Play = @(@(-58, -100), @(-58, 100), @(112, 0))

function Convert-Points($pts, $s, $ox, $oy) {
    [Drawing.PointF[]]($pts | ForEach-Object { [Drawing.PointF]::new($ox + $_[0] * $s, $oy + $_[1] * $s) })
}

# Zeichnet das Symbol. $mode: 'color' (Verlauf + weißes Play) oder 'white' (alles weiß).
function Draw-Symbol([Drawing.Graphics]$g, [float]$s, [float]$ox, [float]$oy, [string]$mode = 'color') {
    $g.SmoothingMode = 'AntiAlias'
    if ($mode -eq 'white') { $brush = New-Object Drawing.SolidBrush ([Drawing.Color]::White) }
    else { $brush = New-Gradient ($ox - 460 * $s) ($ox + 460 * $s) $oy }

    $pen = New-Object Drawing.Pen $brush, (24 * $s)
    $pen.StartCap = 'Round'; $pen.EndCap = 'Round'
    for ($i = 0; $i -lt $BarsX.Count; $i++) {
        foreach ($sign in 1, -1) {
            $x = $ox + $sign * $BarsX[$i] * $s
            $h = $BarsH[$i] * $s / 2
            $g.DrawLine($pen, $x, $oy - $h, $x, $oy + $h)
        }
    }
    $ringPen = New-Object Drawing.Pen $brush, (30 * $s)
    $ringPen.StartCap = 'Round'; $ringPen.EndCap = 'Round'; $ringPen.LineJoin = 'Round'
    $g.DrawLines($ringPen, (Convert-Points $Ring $s $ox $oy))
    $tailPen = New-Object Drawing.Pen $brush, (16 * $s)
    $tailPen.StartCap = 'Round'; $tailPen.EndCap = 'Round'; $tailPen.LineJoin = 'Round'
    $g.DrawLines($tailPen, (Convert-Points $Tail $s $ox $oy))

    $tri = Convert-Points $Play $s $ox $oy
    if ($mode -eq 'white') { $playBrush = New-Object Drawing.SolidBrush ([Drawing.Color]::White) }
    else {
        $playBrush = New-Object Drawing.Drawing2D.LinearGradientBrush ([Drawing.PointF]::new($ox, $oy - 100 * $s)), ([Drawing.PointF]::new($ox, $oy + 100 * $s)), ([Drawing.Color]::White), ([Drawing.Color]::FromArgb(255, 244, 220, 240))
    }
    $g.FillPolygon($playBrush, $tri)
    $playPen = New-Object Drawing.Pen $playBrush, (26 * $s)
    $playPen.LineJoin = 'Round'
    $g.DrawPolygon($playPen, $tri)
}

function New-RoundRect([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object Drawing.Drawing2D.GraphicsPath
    $d = 2 * $r
    $p.AddArc($x, $y, $d, $d, 180, 90); $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90); $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure(); return $p
}

# Dunkler Glas-Hintergrund mit leuchtendem Verlaufsrand (wie im Logo).
function Draw-GlassTile([Drawing.Graphics]$g, [float]$size) {
    $g.SmoothingMode = 'AntiAlias'
    $m = $size * 0.045; $w = $size - 2 * $m; $r = $size * 0.22
    $tile = New-RoundRect $m $m $w $w $r
    $g.FillPath((New-Object Drawing.SolidBrush $Ink), $tile)
    # weiches Leuchten in der Mitte
    $glowPath = New-Object Drawing.Drawing2D.GraphicsPath
    $glowPath.AddEllipse($size * 0.1, $size * 0.12, $size * 0.8, $size * 0.7)
    $glow = New-Object Drawing.Drawing2D.PathGradientBrush $glowPath
    $glow.CenterColor = [Drawing.Color]::FromArgb(70, 120, 20, 90)
    $glow.SurroundColors = @([Drawing.Color]::FromArgb(0, 9, 6, 14))
    $g.SetClip($tile); $g.FillPath($glow, $glowPath); $g.ResetClip()
    # Glas-Glanz oben
    $shine = New-Object Drawing.Drawing2D.LinearGradientBrush ([Drawing.PointF]::new(0, $m)), ([Drawing.PointF]::new(0, $size * 0.5)), ([Drawing.Color]::FromArgb(34, 255, 255, 255)), ([Drawing.Color]::FromArgb(0, 255, 255, 255))
    $g.SetClip($tile); $g.FillRectangle($shine, $m, $m, $w, $size * 0.45); $g.ResetClip()
    # leuchtender Rand
    $rim = New-Gradient $m ($size - $m) ($size / 2)
    foreach ($pair in @(@(0.040, 26), @(0.026, 55), @(0.014, 110), @(0.008, 255))) {
        $c = New-Gradient $m ($size - $m) ($size / 2)
        $pen = New-Object Drawing.Pen $c, ($size * $pair[0])
        $g.CompositingMode = 'SourceOver'
        $bmpAlpha = $pair[1]
        $attr = [Drawing.Color]::FromArgb($bmpAlpha, 255, 255, 255)
        $pen.Color = [Drawing.Color]::FromArgb($bmpAlpha, 255, 40, 90)
        $pen.Brush = New-Gradient $m ($size - $m) ($size / 2)
        $state = $g.Save()
        $g.DrawPath((New-Object Drawing.Pen (New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb([int]($bmpAlpha * 0.0), 0, 0, 0))), 1), $tile)
        $g.Restore($state)
        $tmp = New-Object Drawing.Bitmap ([int]$size), ([int]$size)
        $tg = [Drawing.Graphics]::FromImage($tmp); $tg.SmoothingMode = 'AntiAlias'
        $tg.DrawPath($pen, $tile); $tg.Dispose()
        $cm = New-Object Drawing.Imaging.ColorMatrix
        $cm.Matrix33 = $bmpAlpha / 255
        $ia = New-Object Drawing.Imaging.ImageAttributes; $ia.SetColorMatrix($cm)
        $g.DrawImage($tmp, [Drawing.Rectangle]::new(0, 0, [int]$size, [int]$size), 0, 0, [int]$size, [int]$size, 'Pixel', $ia)
        $tmp.Dispose()
    }
}

function New-Canvas([int]$w, [int]$h) {
    $bmp = New-Object Drawing.Bitmap $w, $h, ([Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.InterpolationMode = 'HighQualityBicubic'; $g.PixelOffsetMode = 'HighQuality'
    $g.Clear([Drawing.Color]::Transparent)
    return @($bmp, $g)
}

function Save-Png($bmp, [string]$path) {
    New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
    $bmp.Save($path, [Drawing.Imaging.ImageFormat]::Png)
}

function Resize($bmp, [int]$size) {
    $c = New-Canvas $size $size
    $c[1].DrawImage($bmp, 0, 0, $size, $size); $c[1].Dispose()
    return $c[0]
}

# App-Icon in einer bestimmten Größe (nur mit Originalbild; sonst das gezeichnete Icon verkleinern).
$iconSymbol = $null
function New-Icon([int]$size) {
    if ($null -eq $iconSymbol) { return Resize $icon $size }
    $c = New-Canvas $size $size
    $bg = [PulseImg]::Tile($size)
    $c[1].DrawImage($bg, [Drawing.Rectangle]::new(0, 0, $size, $size), 0, 0, $size, $size, 'Pixel')
    $w = $size * 0.8; $h = $w * $iconSymbol.Height / $iconSymbol.Width
    $c[1].DrawImage($iconSymbol, [Drawing.RectangleF]::new(($size - $w) / 2, ($size - $h) / 2, $w, $h))
    $c[1].Dispose(); $bg.Dispose()
    return $c[0]
}

function Get-PngBytes($bmp) {
    $ms = New-Object IO.MemoryStream
    $bmp.Save($ms, [Drawing.Imaging.ImageFormat]::Png)
    return , $ms.ToArray()
}

# ---------------------------------------------------------------- Master-Bilder
$S = 1024
# 1) komplettes Icon (Glas-Kachel + Symbol)
$c = New-Canvas $S $S; $icon = $c[0]; $g = $c[1]
Draw-GlassTile $g $S
Draw-Symbol $g 0.88 ($S / 2) ($S / 2 + 6) 'color'
$g.Dispose()

# 2) Android-Vordergrund (transparent, Symbol in der Sicherheitszone: 66 von 108 dp)
function New-Foreground([string]$mode) {
    $c = New-Canvas $S $S
    Draw-Symbol $c[1] 0.6 ($S / 2) ($S / 2 + 4) $mode
    $c[1].Dispose(); return $c[0]
}
$fgColor = New-Foreground 'color'
$fgWhite = New-Foreground 'white'
$fgLight = $fgColor

# 3) Android-Hintergründe (füllen die ganze Fläche, Maske schneidet zu)
$c = New-Canvas $S $S; $bgDark = $c[0]; $g = $c[1]
$g.Clear($Ink)
$gp = New-Object Drawing.Drawing2D.GraphicsPath; $gp.AddEllipse(-100, 40, $S + 200, $S - 80)
$pb = New-Object Drawing.Drawing2D.PathGradientBrush $gp
$pb.CenterColor = [Drawing.Color]::FromArgb(90, 130, 20, 100); $pb.SurroundColors = @([Drawing.Color]::FromArgb(0, 9, 6, 14))
$g.FillPath($pb, $gp); $g.Dispose()

$c = New-Canvas $S $S; $bgGradient = $c[0]; $g = $c[1]
$g.FillRectangle((New-Gradient 0 $S 0), 0, 0, $S, $S); $g.Dispose()

# 4) Logo mit Schriftzug (README / Store)
$LW = 1600; $LH = 600
$c = New-Canvas $LW $LH; $logo = $c[0]; $g = $c[1]
$g.TextRenderingHint = 'AntiAliasGridFit'
$sym = New-Canvas $S $S; Draw-GlassTile $sym[1] $S; Draw-Symbol $sym[1] 0.88 ($S / 2) ($S / 2 + 6) 'color'; $sym[1].Dispose()
$g.DrawImage($sym[0], 30, 30, 540, 540)
$font = New-Object Drawing.Font 'Segoe UI', 190, ([Drawing.FontStyle]::Bold), ([Drawing.GraphicsUnit]::Pixel)
$open = 'Open'; $pulse = 'Pulse'
$fmt = [Drawing.StringFormat]::GenericTypographic
$wOpen = $g.MeasureString($open, $font, 2000, $fmt).Width
$wPulse = $g.MeasureString($pulse, $font, 2000, $fmt).Width
$tx = 610; $ty = 190
$g.DrawString($open, $font, (New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(255, 245, 240, 248))), $tx, $ty, $fmt)
$g.DrawString($pulse, $font, (New-Gradient ($tx + $wOpen) ($tx + $wOpen + $wPulse) 0), ($tx + $wOpen), $ty, $fmt)
$g.Dispose()

# ---------------------------------------------------------------- Originalbild (falls vorhanden) hat Vorrang
# asset/openpulse-logo-original.png: das Logo mit Schriftzug, 1254x1254. Symbol liegt bei
# x 100..1155 / y 195..725, der Schriftzug darunter.
$original = Join-Path $root 'asset\openpulse-logo-original.png'
if (Test-Path $original) {
    $src = [Drawing.Bitmap]::FromFile($original)
    $k = $src.Width / 1254.0
    $symRect = [Drawing.RectangleF]::new(108 * $k, 195 * $k, 1040 * $k, 530 * $k)

    # Symbol freistellen: dunkler Hintergrund wird transparent (Helligkeit -> Deckkraft).
    $sym = [PulseImg]::Crop($src, [int]$symRect.X, [int]$symRect.Y, [int]$symRect.Width, [int]$symRect.Height)
    [PulseImg]::LumaToAlpha($sym, 58)
    # In den oberen Ecken des Ausschnitts liegt noch ein Rest vom Leuchten des Rahmens.
    [PulseImg]::Clear($sym, 0, 0, [int](130 * $k), [int](100 * $k))
    [PulseImg]::Clear($sym, [int](980 * $k), 0, [int](60 * $k), [int](60 * $k))
    $symLight = [PulseImg]::Copy($sym); [PulseImg]::TintWhite($symLight)

    # App-Icon: Kachel mit gleichmäßigem Leuchtrahmen, Symbol groß und mittig.
    # Jede Größe wird eigens gezeichnet, damit der Rahmen auch klein scharf bleibt.
    $iconSymbol = $sym
    $icon = New-Icon $S

    # Android-Vordergrund: nur das Symbol, passend in die runde Sicherheitszone.
    $c = New-Canvas $S $S; $fgColor = $c[0]; $g = $c[1]
    $w = $S * 0.62; $h = $w * $sym.Height / $sym.Width
    $g.DrawImage($sym, [Drawing.RectangleF]::new(($S - $w) / 2, ($S - $h) / 2, $w, $h))
    $g.Dispose()

    $c = New-Canvas $S $S; $fgLight = $c[0]
    $c[1].DrawImage($symLight, [Drawing.RectangleF]::new(($S - $w) / 2, ($S - $h) / 2, $w, $h)); $c[1].Dispose()

    $symWhite = [PulseImg]::Copy($sym); [PulseImg]::ToWhite($symWhite)
    $c = New-Canvas $S $S; $fgWhite = $c[0]
    $c[1].DrawImage($symWhite, [Drawing.RectangleF]::new(($S - $w) / 2, ($S - $h) / 2, $w, $h)); $c[1].Dispose()

    $c = New-Canvas $S $S; $bgDark = $c[0]; $c[1].Clear([Drawing.Color]::FromArgb(255, 2, 0, 1)); $c[1].Dispose()

    $glass = [LiquidGlass]::Plate([LiquidGlass]::Scene($symLight, $S, 0.7, $false, $false), 0.02, $false, $false)
    $glassDark = [LiquidGlass]::Plate([LiquidGlass]::Scene($sym, $S, 0.7, $true, $false), 0.02, $true, $false)
    $symPixel = [PulseImg]::PixelSymbol(32)
    function New-Layer($symbol) {
        $c = New-Canvas $S $S; $lh = $w * $symbol.Height / $symbol.Width
        $c[1].DrawImage($symbol, [Drawing.RectangleF]::new(($S - $w) / 2, ($S - $lh) / 2, $w, $lh)); $c[1].Dispose()
        return $c[0]
    }
    # Handys schneiden das Icon selbst zu, viele rund: dort ist es eine runde Linse, sonst die Platte.
    # Beide füllen genau den sichtbaren Teil (72 von 108 dp). Die App wählt nach der Form des Handys.
    $lens = [LiquidGlass]::Plate([LiquidGlass]::Scene($symLight, $S, 0.68, $false, $true), 0.02, $false, $true)
    $lensDark = [LiquidGlass]::Plate([LiquidGlass]::Scene($sym, $S, 0.68, $true, $true), 0.02, $true, $true)
    function New-GlassLayer([Drawing.Bitmap]$plate) {
        $c = New-Canvas $S $S; $w = $S * 72 / 108 * 1.04
        $c[1].DrawImage($plate, [Drawing.RectangleF]::new(($S - $w) / 2, ($S - $w) / 2, $w, $w)); $c[1].Dispose()
        return $c[0]
    }
    $fgGlassSquare = New-GlassLayer $glass; $fgGlassDarkSquare = New-GlassLayer $glassDark
    $fgGlass = New-GlassLayer $lens; $fgGlassDark = New-GlassLayer $lensDark
    $c = New-Canvas $S $S; $bgGlassDark = $c[0]; $c[1].Clear([Drawing.Color]::FromArgb(255, 24, 21, 32)); $c[1].Dispose()
    $c = New-Canvas $S $S; $bgGlass = $c[0]; $c[1].Clear([Drawing.Color]::FromArgb(255, 238, 236, 244)); $c[1].Dispose()
    $fgPixel = New-Layer $symPixel

    # Logo mit Schriftzug = Original, außerhalb des Rahmens durchsichtig.
    $logoSrc = [PulseImg]::Copy($src)
    [PulseImg]::ClearOutside($logoSrc, 16, 150)
    $logo = Resize $logoSrc 1024
}

# ---------------------------------------------------------------- Ausgabe
$out = @{
    composeIcon = Join-Path $root 'composeApp\icon'
    composeRes  = Join-Path $root 'composeApp\src\commonMain\composeResources\drawable'
    androidRes  = Join-Path $root 'androidApp\src\main\res'
    asset       = Join-Path $root 'asset'
}

Save-Png $icon (Join-Path $out.asset 'openpulse-icon.png')
Save-Png $logo (Join-Path $out.asset 'openpulse-logo.png')

# Desktop: Linux/Fenster-PNG, Windows-ICO, macOS-ICNS
$png512 = New-Icon 512
Save-Png $png512 (Join-Path $out.composeIcon 'circle_app_icon.png')
Save-Png $png512 (Join-Path $out.composeIcon 'rounded_app_icon.png')

function Write-Ico([string]$path, [int[]]$sizes) {
    $images = $sizes | ForEach-Object { , (Get-PngBytes (New-Icon $_)) }
    $fs = [IO.File]::Create($path); $bw = New-Object IO.BinaryWriter $fs
    $bw.Write([UInt16]0); $bw.Write([UInt16]1); $bw.Write([UInt16]$sizes.Count)
    $offset = 6 + 16 * $sizes.Count
    for ($i = 0; $i -lt $sizes.Count; $i++) {
        $d = if ($sizes[$i] -ge 256) { 0 } else { $sizes[$i] }
        $bw.Write([byte]$d); $bw.Write([byte]$d); $bw.Write([byte]0); $bw.Write([byte]0)
        $bw.Write([UInt16]1); $bw.Write([UInt16]32); $bw.Write([UInt32]$images[$i].Length); $bw.Write([UInt32]$offset)
        $offset += $images[$i].Length
    }
    foreach ($img in $images) { $bw.Write($img) }
    $bw.Close()
}
Write-Ico (Join-Path $out.composeIcon 'circle_app_icon.ico') @(16, 24, 32, 48, 64, 128, 256)

function Write-BE([IO.BinaryWriter]$bw, [UInt32]$v) { $b = [BitConverter]::GetBytes($v); [Array]::Reverse($b); $bw.Write($b) }
function Write-Icns([string]$path) {
    $chunks = @(@('ic10', 1024), @('ic09', 512), @('ic08', 256), @('ic07', 128)) | ForEach-Object {
        , @($_[0], (Get-PngBytes (New-Icon $_[1])))
    }
    $total = 8; foreach ($ch in $chunks) { $total += 8 + $ch[1].Length }
    $fs = [IO.File]::Create($path); $bw = New-Object IO.BinaryWriter $fs
    $bw.Write([Text.Encoding]::ASCII.GetBytes('icns')); Write-BE $bw $total
    foreach ($ch in $chunks) { $bw.Write([Text.Encoding]::ASCII.GetBytes($ch[0])); Write-BE $bw (8 + $ch[1].Length); $bw.Write($ch[1]) }
    $bw.Close()
}
Write-Icns (Join-Path $out.composeIcon 'rounded_app_icon.icns')
Write-Icns (Join-Path $out.composeIcon 'circle_app_icon.icns')

# Fenster-Icon (Taskleiste): jede Größe einzeln, siehe WindowIcon.kt
foreach ($px in 16, 20, 24, 32, 40, 48, 64, 128, 256) {
    Save-Png (New-Icon $px) (Join-Path $root "composeApp\src\jvmMain\resources\window-icon\$px.png")
}

# Die übrigen Logos als Kachel: abgerundete Fläche, Symbol so groß wie im Standard-Logo.
function New-Tile([int]$size, $bg, $symbol, [Drawing.Bitmap]$plate) {
    if ($plate) { return Resize $plate $size }
    $c = New-Canvas $size $size; $g = $c[1]
    $m = [Math]::Max(0.5, $size * 0.02); $w = $size - 2 * $m; $shape = New-RoundRect $m $m $w $w ($w * 0.25)
    if ($bg -is [Drawing.Color]) { $brush = New-Object Drawing.SolidBrush $bg }
    else {
        $brush = New-Object Drawing.TextureBrush $bg, ([Drawing.Drawing2D.WrapMode]::TileFlipXY)
        $brush.ScaleTransform($size / $bg.Width, $size / $bg.Height)
    }
    $g.FillPath($brush, $shape)
    $sw = $size * 0.8; $sh = $sw * $symbol.Height / $symbol.Width
    $g.DrawImage($symbol, [Drawing.RectangleF]::new(($size - $sw) / 2, ($size - $sh) / 2, $sw, $sh))
    $g.Dispose(); return $c[0]
}
$tiles = @{
    'glass'            = @($null, $null, $glass)
    'glass_dark'       = @($null, $null, $glassDark)
    'old_school'       = @($bgGradient, $symWhite, $null)
    'minimalism_light' = @([Drawing.Color]::White, $symLight, $null)
    'minimalism_dark'  = @([Drawing.Color]::Black, $symWhite, $null)
    'pixel'            = @($bgDark, $symPixel, $null)
}
foreach ($name in $tiles.Keys) {
    $t = $tiles[$name]
    foreach ($px in 16, 20, 24, 32, 40, 48, 64, 128, 256) {
        Save-Png (New-Tile $px $t[0] $t[1] $t[2]) (Join-Path $root "composeApp\src\jvmMain\resources\window-icon\$name\$px.png")
    }
}

# In-App-Bilder (Splash, Einstellungen, Icon-Auswahl)
Save-Png $png512 (Join-Path $out.composeRes 'app_icon.png')
Save-Png $png512 (Join-Path $out.composeRes 'circle_app_icon.png')
function Save-Variant([string]$name, $bg, $fg) {
    $c = New-Canvas 256 256
    $clip = New-RoundRect 0 0 256 256 56
    $c[1].SetClip($clip)
    if ($bg -is [Drawing.Color]) { $c[1].Clear($bg) } else { $c[1].DrawImage($bg, 0, 0, 256, 256) }
    $c[1].DrawImage($fg, -40, -40, 336, 336)
    $c[1].Dispose(); Save-Png $c[0] (Join-Path $out.composeRes $name)
}
Save-Png (New-Icon 256) (Join-Path $out.composeRes 'app_icon_option_liquid_glass.png')
Save-Variant 'app_icon_option_minimalism_light.png' ([Drawing.Color]::White) $fgLight
Save-Variant 'app_icon_option_minimalism_dark.png' ([Drawing.Color]::Black) $fgWhite
Save-Variant 'app_icon_option_old_school.png' $bgGradient $fgWhite
Save-Png (New-Tile 256 $bgDark $symPixel) (Join-Path $out.composeRes 'app_icon_option_pixel.png')
Save-Png (Resize $glass 256) (Join-Path $out.composeRes 'app_icon_option_glass.png')
Save-Png (Resize $glassDark 256) (Join-Path $out.composeRes 'app_icon_option_glass_dark.png')

# Android: adaptive Icons in allen Dichten
$densities = @{ 'mdpi' = 1; 'hdpi' = 1.5; 'xhdpi' = 2; 'xxhdpi' = 3; 'xxxhdpi' = 4 }
foreach ($d in $densities.Keys) {
    $dir = Join-Path $out.androidRes "mipmap-$d"
    Get-ChildItem $dir -Filter 'ic_launcher*.webp' -ErrorAction SilentlyContinue | Remove-Item -Force
    $layer = [int](108 * $densities[$d]); $legacy = [int](48 * $densities[$d])
    Save-Png (Resize $fgColor $layer) (Join-Path $dir 'ic_launcher_foreground.png')
    Save-Png (Resize $fgWhite $layer) (Join-Path $dir 'ic_launcher_white_foreground.png')
    Save-Png (Resize $fgLight $layer) (Join-Path $dir 'ic_launcher_light_foreground.png')
    Save-Png (Resize $fgPixel $layer) (Join-Path $dir 'ic_launcher_pixel_foreground.png')
    Save-Png (Resize $fgGlass $layer) (Join-Path $dir 'ic_launcher_glass_foreground.png')
    Save-Png (Resize $fgGlassSquare $layer) (Join-Path $dir 'ic_launcher_glass_square_foreground.png')
    Save-Png (Resize $fgGlassDarkSquare $layer) (Join-Path $dir 'ic_launcher_glass_dark_square_foreground.png')
    Save-Png (Resize $bgGlass $layer) (Join-Path $dir 'ic_launcher_glass_background.png')
    Save-Png (Resize $fgGlassDark $layer) (Join-Path $dir 'ic_launcher_glass_dark_foreground.png')
    Save-Png (Resize $bgGlassDark $layer) (Join-Path $dir 'ic_launcher_glass_dark_background.png')
    Save-Png (Resize $bgDark $layer) (Join-Path $dir 'ic_launcher_background.png')
    Save-Png (Resize $bgGradient $layer) (Join-Path $dir 'ic_launcher_gradient_background.png')
    Save-Png (New-Icon $legacy) (Join-Path $dir 'ic_launcher.png')
    Save-Png (New-Icon $legacy) (Join-Path $dir 'ic_launcher_round.png')
}

# Themed-Icon (Android 13+): Symbol als Vektor
function Format-Path($pts, $s, $o) {
    $first = $true
    ($pts | ForEach-Object {
        $cmd = if ($first) { 'M' } else { 'L' }; $first = $false
        '{0}{1:0.###},{2:0.###}' -f $cmd, ($o + $_[0] * $s), ($o + $_[1] * $s)
    }) -join ' '
}
$vs = 0.062; $vo = 54
$inv = [Globalization.CultureInfo]::InvariantCulture
$bars = for ($i = 0; $i -lt $BarsX.Count; $i++) {
    foreach ($sign in 1, -1) {
        $x = $vo + $sign * $BarsX[$i] * $vs; $h = $BarsH[$i] * $vs / 2
        [string]::Format($inv, 'M{0:0.###},{1:0.###} L{0:0.###},{2:0.###}', $x, ($vo - $h), ($vo + $h))
    }
}
[Threading.Thread]::CurrentThread.CurrentCulture = $inv
$ringD = Format-Path $Ring $vs $vo
$tailD = Format-Path $Tail $vs $vo
$playD = (Format-Path $Play $vs $vo) + ' Z'
$vector = @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/icons/generate-icons.ps1 -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:pathData="$($bars -join ' ')" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="$([string]::Format($inv, '{0:0.###}', 24 * $vs))" android:strokeLineCap="round" />
    <path android:pathData="$ringD" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="$([string]::Format($inv, '{0:0.###}', 30 * $vs))" android:strokeLineCap="round" android:strokeLineJoin="round" />
    <path android:pathData="$tailD" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="$([string]::Format($inv, '{0:0.###}', 16 * $vs))" android:strokeLineCap="round" android:strokeLineJoin="round" />
    <path android:pathData="$playD" android:fillColor="#FFFFFFFF" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="$([string]::Format($inv, '{0:0.###}', 26 * $vs))" android:strokeLineJoin="round" />
</vector>
"@
[IO.File]::WriteAllText((Join-Path $out.androidRes 'drawable\monochrome.xml'), $vector, (New-Object Text.UTF8Encoding $false))

Write-Host 'Icons erzeugt.'
