using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Text;

namespace LanMediaServer.Media
{
    /// <summary>
    /// Zero-dependency ISO/IEC 18004 QR Code (ECC Level L, Versions 1..6, Byte mode) generator
    /// for rendering a scannable LAN portal / APK download QR code directly in the PC Tray Console.
    /// </summary>
    public static class QrGenerator
    {
        // Total codewords & ECC codewords (Level L, single block for V1..V5, 2 blocks for V6)
        private static readonly int[] DataCodewordsL = { 0, 19, 34, 55, 80, 108, 136 };
        private static readonly int[] EccPerBlockL   = { 0, 7, 10, 15, 20, 26, 18 };
        private static readonly int[] NumBlocksL     = { 0, 1, 1, 1, 1, 1, 2 };
        private static readonly int[][] AlignCenters = new int[][]
        {
            new int[0],
            new int[0],
            new int[] { 6, 18 },
            new int[] { 6, 22 },
            new int[] { 6, 26 },
            new int[] { 6, 30 },
            new int[] { 6, 34 }
        };

        public static Bitmap RenderQrBitmap(string text, int pixelSize)
        {
            bool[,] modules = Encode(text ?? "");
            int n = modules.GetLength(0);
            int quiet = 3;
            int total = n + quiet * 2;
            int scale = Math.Max(2, pixelSize / total);
            int imgSize = total * scale;

            Bitmap bmp = new Bitmap(imgSize, imgSize);
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = SmoothingMode.None;
                g.InterpolationMode = InterpolationMode.NearestNeighbor;
                g.Clear(Color.White);
                using (Brush dark = new SolidBrush(Color.FromArgb(18, 22, 30)))
                {
                    for (int y = 0; y < n; y++)
                    {
                        for (int x = 0; x < n; x++)
                        {
                            if (modules[y, x])
                            {
                                g.FillRectangle(dark, (x + quiet) * scale, (y + quiet) * scale, scale, scale);
                            }
                        }
                    }
                }
            }
            return bmp;
        }

        public static bool[,] Encode(string text)
        {
            byte[] payload = Encoding.UTF8.GetBytes(text);
            int ver = 1;
            while (ver <= 6 && payload.Length + 2 > DataCodewordsL[ver]) ver++;
            if (ver > 6) throw new ArgumentException("QR text too long for compact V1..V6 encoder");

            int totalData = DataCodewordsL[ver];
            byte[] dataCw = BuildDataCodewords(payload, totalData);
            byte[] finalCodewords = BuildFinalMessage(dataCw, ver);

            int size = ver * 4 + 17;
            bool[,] modules = new bool[size, size];
            bool[,] isFunc = new bool[size, size];

            DrawFunctionPatterns(modules, isFunc, ver, size);
            DrawCodewords(modules, isFunc, finalCodewords, size);

            // Pick best mask (0..7) with lowest penalty
            int bestMask = 0;
            int bestPenalty = int.MaxValue;
            bool[,] bestGrid = null;

            for (int mask = 0; mask < 8; mask++)
            {
                bool[,] candidate = (bool[,])modules.Clone();
                ApplyMask(candidate, isFunc, size, mask);
                DrawFormatBits(candidate, isFunc, size, mask);
                int pen = ComputePenalty(candidate, size);
                if (pen < bestPenalty)
                {
                    bestPenalty = pen;
                    bestMask = mask;
                    bestGrid = candidate;
                }
            }

            return bestGrid;
        }

        private static byte[] BuildDataCodewords(byte[] utf8, int capacityBytes)
        {
            int maxBits = capacityBytes * 8;
            bool[] bits = new bool[maxBits];
            int pos = 0;

            // Mode indicator: Byte = 0100
            AppendBits(bits, ref pos, 0x4, 4);
            // Character count (8 bits for V1..V9 byte mode)
            AppendBits(bits, ref pos, utf8.Length, 8);
            for (int i = 0; i < utf8.Length; i++)
                AppendBits(bits, ref pos, utf8[i], 8);

            // Terminator (up to 4 zeros)
            int term = Math.Min(4, maxBits - pos);
            AppendBits(bits, ref pos, 0, term);

            // Pad to byte boundary
            while (pos % 8 != 0) pos++;

            // Pad bytes 0xEC, 0x11
            int padIdx = 0;
            while (pos < maxBits)
            {
                AppendBits(bits, ref pos, (padIdx % 2 == 0) ? 0xEC : 0x11, 8);
                padIdx++;
            }

            byte[] outBytes = new byte[capacityBytes];
            for (int i = 0; i < capacityBytes; i++)
            {
                int b = 0;
                for (int k = 0; k < 8; k++)
                {
                    b = (b << 1) | (bits[i * 8 + k] ? 1 : 0);
                }
                outBytes[i] = (byte)b;
            }
            return outBytes;
        }

        private static void AppendBits(bool[] arr, ref int pos, int val, int len)
        {
            for (int i = len - 1; i >= 0; i--)
            {
                arr[pos++] = ((val >> i) & 1) != 0;
            }
        }

        private static byte[] BuildFinalMessage(byte[] data, int ver)
        {
            int numBlocks = NumBlocksL[ver];
            int eccLen = EccPerBlockL[ver];
            byte[] gen = ReedSolomonGenerator(eccLen);

            byte[][] dataBlocks = new byte[numBlocks][];
            byte[][] eccBlocks = new byte[numBlocks][];
            int blockDataLen = data.Length / numBlocks;

            for (int b = 0; b < numBlocks; b++)
            {
                dataBlocks[b] = new byte[blockDataLen];
                Array.Copy(data, b * blockDataLen, dataBlocks[b], 0, blockDataLen);
                eccBlocks[b] = ReedSolomonRemainder(dataBlocks[b], gen);
            }

            byte[] result = new byte[data.Length + numBlocks * eccLen];
            int idx = 0;
            for (int i = 0; i < blockDataLen; i++)
                for (int b = 0; b < numBlocks; b++)
                    result[idx++] = dataBlocks[b][i];

            for (int i = 0; i < eccLen; i++)
                for (int b = 0; b < numBlocks; b++)
                    result[idx++] = eccBlocks[b][i];

            return result;
        }

        private static byte[] ReedSolomonGenerator(int degree)
        {
            byte[] res = new byte[degree];
            res[degree - 1] = 1;
            byte root = 1;
            for (int i = 0; i < degree; i++)
            {
                for (int j = 0; j < degree; j++)
                {
                    res[j] = GfMul(res[j], root);
                    if (j + 1 < degree) res[j] ^= res[j + 1];
                }
                root = GfMul(root, 0x02);
            }
            return res;
        }

        private static byte[] ReedSolomonRemainder(byte[] data, byte[] gen)
        {
            byte[] rem = new byte[gen.Length];
            for (int i = 0; i < data.Length; i++)
            {
                byte factor = (byte)(data[i] ^ rem[0]);
                Array.Copy(rem, 1, rem, 0, rem.Length - 1);
                rem[rem.Length - 1] = 0;
                for (int j = 0; j < gen.Length; j++)
                {
                    rem[j] ^= GfMul(gen[j], factor);
                }
            }
            return rem;
        }

        private static byte GfMul(byte x, byte y)
        {
            int z = 0;
            for (int i = 7; i >= 0; i--)
            {
                z = (z << 1) ^ ((z >> 7) * 0x11D);
                z ^= ((y >> i) & 1) * x;
            }
            return (byte)z;
        }

        private static void DrawFunctionPatterns(bool[,] mod, bool[,] isFunc, int ver, int size)
        {
            // Timing patterns
            for (int i = 0; i < size; i++)
            {
                SetFunc(mod, isFunc, 6, i, i % 2 == 0);
                SetFunc(mod, isFunc, i, 6, i % 2 == 0);
            }

            // 3 Finder patterns
            DrawFinder(mod, isFunc, 3, 3, size);
            DrawFinder(mod, isFunc, size - 4, 3, size);
            DrawFinder(mod, isFunc, 3, size - 4, size);

            // Alignment patterns
            int[] align = AlignCenters[ver];
            for (int i = 0; i < align.Length; i++)
            {
                for (int j = 0; j < align.Length; j++)
                {
                    if ((i == 0 && j == 0) || (i == 0 && j == align.Length - 1) || (i == align.Length - 1 && j == 0))
                        continue;
                    DrawAlignment(mod, isFunc, align[i], align[j]);
                }
            }

            // Reserve format info & dark module
            DrawFormatBits(mod, isFunc, size, 0);
        }

        private static void DrawFinder(bool[,] mod, bool[,] isFunc, int cx, int cy, int size)
        {
            for (int dy = -4; dy <= 4; dy++)
            {
                for (int dx = -4; dx <= 4; dx++)
                {
                    int xx = cx + dx, yy = cy + dy;
                    if (xx >= 0 && xx < size && yy >= 0 && yy < size)
                    {
                        int dist = Math.Max(Math.Abs(dx), Math.Abs(dy));
                        SetFunc(mod, isFunc, xx, yy, dist != 2 && dist != 4);
                    }
                }
            }
        }

        private static void DrawAlignment(bool[,] mod, bool[,] isFunc, int cx, int cy)
        {
            for (int dy = -2; dy <= 2; dy++)
            {
                for (int dx = -2; dx <= 2; dx++)
                {
                    SetFunc(mod, isFunc, cx + dx, cy + dy, Math.Max(Math.Abs(dx), Math.Abs(dy)) != 1);
                }
            }
        }

        private static void DrawFormatBits(bool[,] mod, bool[,] isFunc, int size, int mask)
        {
            // ECC Level L = indicator 01
            int data = (1 << 3) | mask;
            int rem = data;
            for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537);
            int bits = ((data << 10) | rem) ^ 0x5412;

            for (int i = 0; i <= 5; i++) SetFunc(mod, isFunc, 8, i, ((bits >> i) & 1) != 0);
            SetFunc(mod, isFunc, 8, 7, ((bits >> 6) & 1) != 0);
            SetFunc(mod, isFunc, 8, 8, ((bits >> 7) & 1) != 0);
            SetFunc(mod, isFunc, 7, 8, ((bits >> 8) & 1) != 0);
            for (int i = 9; i < 15; i++) SetFunc(mod, isFunc, 14 - i, 8, ((bits >> i) & 1) != 0);

            for (int i = 0; i < 8; i++) SetFunc(mod, isFunc, size - 1 - i, 8, ((bits >> i) & 1) != 0);
            for (int i = 8; i < 15; i++) SetFunc(mod, isFunc, 8, size - 15 + i, ((bits >> i) & 1) != 0);
            SetFunc(mod, isFunc, 8, size - 8, true); // Fixed dark module
        }

        private static void SetFunc(bool[,] mod, bool[,] isFunc, int x, int y, bool dark)
        {
            mod[y, x] = dark;
            isFunc[y, x] = true;
        }

        private static void DrawCodewords(bool[,] mod, bool[,] isFunc, byte[] data, int size)
        {
            int bitIdx = 0;
            int totalBits = data.Length * 8;
            for (int right = size - 1; right >= 1; right -= 2)
            {
                if (right == 6) right = 5;
                for (int vert = 0; vert < size; vert++)
                {
                    for (int j = 0; j < 2; j++)
                    {
                        int x = right - j;
                        bool upward = ((right + 1) & 2) == 0;
                        int y = upward ? (size - 1 - vert) : vert;
                        if (!isFunc[y, x] && bitIdx < totalBits)
                        {
                            mod[y, x] = ((data[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) != 0;
                            bitIdx++;
                        }
                    }
                }
            }
        }

        private static void ApplyMask(bool[,] mod, bool[,] isFunc, int size, int mask)
        {
            for (int y = 0; y < size; y++)
            {
                for (int x = 0; x < size; x++)
                {
                    if (isFunc[y, x]) continue;
                    bool invert = false;
                    switch (mask)
                    {
                        case 0: invert = (x + y) % 2 == 0; break;
                        case 1: invert = y % 2 == 0; break;
                        case 2: invert = x % 3 == 0; break;
                        case 3: invert = (x + y) % 3 == 0; break;
                        case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                        case 5: invert = (x * y) % 2 + (x * y) % 3 == 0; break;
                        case 6: invert = ((x * y) % 2 + (x * y) % 3) % 2 == 0; break;
                        case 7: invert = ((x + y) % 2 + (x * y) % 3) % 2 == 0; break;
                    }
                    if (invert) mod[y, x] = !mod[y, x];
                }
            }
        }

        private static int ComputePenalty(bool[,] mod, int size)
        {
            int pen = 0;
            for (int y = 0; y < size; y++)
            {
                int run = 1;
                for (int x = 1; x < size; x++)
                {
                    if (mod[y, x] == mod[y, x - 1]) { run++; if (run == 5) pen += 3; else if (run > 5) pen++; }
                    else run = 1;
                }
            }
            for (int x = 0; x < size; x++)
            {
                int run = 1;
                for (int y = 1; y < size; y++)
                {
                    if (mod[y, x] == mod[y - 1, x]) { run++; if (run == 5) pen += 3; else if (run > 5) pen++; }
                    else run = 1;
                }
            }
            return pen;
        }
    }
}
