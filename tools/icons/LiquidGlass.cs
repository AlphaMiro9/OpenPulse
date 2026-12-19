using System; using System.Drawing; using System.Drawing.Imaging; using System.Runtime.InteropServices;

// Zeichnet eine dicke Glasplatte über ein Bild: In der Mitte sieht man es unverändert, am gewölbten
// Rand bricht sich das Licht, Rot und Blau unterschiedlich stark.
public static class LiquidGlass {
    static double Mix(double a, double b, double t) { return a + (b - a) * t; }
    static double Clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    static double Bump(double x, double at, double width) { double d = (x - at) / width; return Math.Exp(-d * d); }

    static byte[] Read(Bitmap b, out int stride) {
        var data = b.LockBits(new Rectangle(0, 0, b.Width, b.Height), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
        stride = data.Stride; var bytes = new byte[stride * b.Height];
        Marshal.Copy(data.Scan0, bytes, 0, bytes.Length); b.UnlockBits(data); return bytes;
    }
    static double Sample(byte[] px, int stride, int n, double x, double y, int channel) {
        x = Math.Max(0, Math.Min(n - 1.001, x)); y = Math.Max(0, Math.Min(n - 1.001, y));
        int x0 = (int)x, y0 = (int)y; double fx = x - x0, fy = y - y0; int i = y0 * stride + x0 * 4 + channel;
        return Mix(Mix(px[i], px[i + 4], fx), Mix(px[i + stride], px[i + stride + 4], fx), fy);
    }

    // Was unter dem Glas liegt: heller oder schwarzer Grund, an zwei Ecken die Logofarben, damit der Rand sie einfangen kann.
    public static Bitmap Scene(Bitmap symbol, int n, double symbolWidth, bool dark, bool round) {
        var b = new Bitmap(n, n, PixelFormat.Format32bppArgb);
        using (var g = Graphics.FromImage(b)) {
            g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
            g.Clear(dark ? Color.FromArgb(255, 9, 7, 14) : Color.FromArgb(255, 250, 249, 252));
            double w = n * symbolWidth, h = w * symbol.Height / symbol.Width;
            double near = round ? 0.165 : 0.085, far = 1 - near;           // die Ecken, beim Kreis seine Diagonale
            Drop(g, n, far, near, 0.30, Color.FromArgb(255, 96, 30, 255), Color.FromArgb(255, 20, 120, 255));
            Drop(g, n, near, far, 0.30, Color.FromArgb(255, 255, 24, 70), Color.FromArgb(255, 255, 120, 40));
            g.DrawImage(symbol, (float)((n - w) / 2), (float)((n - h) / 2), (float)w, (float)h);
        }
        return b;
    }
    // Farbtropfen in einer Ecke, quer zur Diagonale gestreckt wie Flüssigkeit, die sich am Rand sammelt.
    static void Drop(Graphics g, int n, double cx, double cy, double size, Color inner, Color outer) {
        var state = g.Save();
        g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
        g.TranslateTransform((float)(n * cx), (float)(n * cy)); g.RotateTransform(45);
        float rx = (float)(n * size), ry = (float)(n * size * 0.40);
        using (var p = new System.Drawing.Drawing2D.GraphicsPath()) {
            p.AddEllipse(-rx, -ry, 2 * rx, 2 * ry);
            using (var brush = new System.Drawing.Drawing2D.PathGradientBrush(p)) {
                var mix = new System.Drawing.Drawing2D.ColorBlend(4);
                mix.Colors = new[] { Color.FromArgb(0, outer), Color.FromArgb(150, outer), inner, inner };
                mix.Positions = new[] { 0f, 0.10f, 0.30f, 1f };
                brush.InterpolationColors = mix; g.FillPath(brush, p);
            }
        }
        g.Restore(state);
    }

    // [inset]: freier Rand um die Platte, als Anteil der Bildbreite.
    public static Bitmap Plate(Bitmap scene, double inset, bool dark, bool round) {
        int n = scene.Width, stride; var src = Read(scene, out stride); var dst = new byte[stride * n];
        double m = n * inset, w = n - 2 * m, r = w * (round ? 0.5 : 0.27), bevel = w * 0.115, c = n / 2.0, half = w / 2 - r;
        double lx = -0.64, ly = -0.77; // Licht von links oben
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double px = x + 0.5 - c, py = y + 0.5 - c, qx = Math.Abs(px) - half, qy = Math.Abs(py) - half;
            double ox = Math.Max(qx, 0), oy = Math.Max(qy, 0), len = Math.Sqrt(ox * ox + oy * oy);
            double d = r - len - Math.Min(Math.Max(qx, qy), 0);          // Abstand vom Rand nach innen
            double cover = Clamp(d + 0.5); if (cover <= 0) continue;
            double nx, ny;                                                // nach außen zeigende Richtung
            if (len > 1e-6) { nx = ox / len * Math.Sign(px); ny = oy / len * Math.Sign(py); }
            else if (qx > qy) { nx = Math.Sign(px); ny = 0; } else { nx = 0; ny = Math.Sign(py); }
            double t = Clamp(d / bevel), slope = 1 - t, u = d / bevel;
            // Die Wölbung ist ein Viertelkreis: ganz außen steht das Glas fast senkrecht und bricht am stärksten.
            double bend = 1 - Math.Sqrt(Math.Max(0, 1 - slope * slope));
            double light = nx * lx + ny * ly, diagonal = nx * ny;         // >0 links oben und rechts unten
            double shift = w * 0.135 * bend;
            var col = new double[3];
            for (int ch = 0; ch < 3; ch++) {                               // 0 = Blau, 1 = Grün, 2 = Rot
                double k = ch == 0 ? 1.45 : ch == 1 ? 1.0 : 0.60;
                col[ch] = Sample(src, stride, n, x - nx * shift * k, y - ny * shift * k, ch);
            }
            // Regenbogensaum an den Ecken rechts oben und links unten.
            double arc = Math.Pow(Clamp(-diagonal * 2), 1.5);
            double[] hue = { 0.20, 0.36, 0.50, 0.64 };
            double[][] tone = { new double[] { 40, 60, 255 }, new double[] { 60, 150, 255 }, new double[] { 190, 30, 235 }, new double[] { 255, 90, 60 } };
            for (int i = 0; i < 4; i++) {
                double k = arc * 0.40 * Bump(u, hue[i], 0.085);
                col[2] = Mix(col[2], tone[i][0], k); col[1] = Mix(col[1], tone[i][1], k); col[0] = Mix(col[0], tone[i][2], k);
            }
            // Tiefe: grauer Schatten in der Kehle, helle Kanten dort, wo das Licht hinkommt.
            double shade = 0.34 * Bump(u, 0.13, 0.055) + 0.13 * Bump(u, 0.95, 0.06) + 0.20 * Bump(u, 0.47, 0.05);
            double lit = Math.Pow(Math.Abs(light), 1.4);
            double shine = Clamp((0.45 + 0.55 * lit) * Bump(d, w * 0.004, w * 0.005) + (1 - 0.75 * arc) * ((0.20 + 0.80 * lit) * 0.9 * Bump(u, 0.30, 0.045) + (0.15 + 0.85 * lit) * 0.75 * Bump(u, 0.70, 0.05)));
            // Schwarzes Glas: feinere Lichtkanten, dafür etwas Eigenlicht im Rand, sonst verschwindet er im Dunkeln.
            double body = dark ? 0.13 * slope * (0.5 + 0.5 * lit) : 0;
            if (dark) shine *= 0.30 + 0.55 * lit;
            for (int ch = 0; ch < 3; ch++) {
                double v = col[ch] * (1 - shade); if (ch == 0) v += 8 * shade;
                // Zarter Schein über der Fläche.
                v = Mix(v, ch == 1 ? 190 : 225, body);
                v = Mix(v, 255, (dark ? 0.09 : 0.05) * Clamp(1 - (px + py) / w - 0.6));
                dst[y * stride + x * 4 + ch] = (byte)Math.Max(0, Math.Min(255, Mix(v, 255, shine)));
            }
            dst[y * stride + x * 4 + 3] = (byte)(255 * cover);
        }
        var o = new Bitmap(n, n, PixelFormat.Format32bppArgb);
        var od = o.LockBits(new Rectangle(0, 0, n, n), ImageLockMode.WriteOnly, PixelFormat.Format32bppArgb);
        Marshal.Copy(dst, 0, od.Scan0, dst.Length); o.UnlockBits(od); return o;
    }
}
