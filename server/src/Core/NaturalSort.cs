using System;
using System.Collections.Generic;
using System.Text;

namespace LanMediaServer.Core
{
    /// <summary>
    /// Zero-allocation natural sort comparer + Fuzzy & Pinyin initials matching engine.
    /// </summary>
    public static class NaturalSort
    {
        public static int Compare(string a, string b)
        {
            if (ReferenceEquals(a, b)) return 0;
            if (a == null) return -1;
            if (b == null) return 1;

            int ia = 0, ib = 0;
            int na = a.Length, nb = b.Length;

            while (ia < na && ib < nb)
            {
                char ca = a[ia];
                char cb = b[ib];

                bool da = ca >= '0' && ca <= '9';
                bool db = cb >= '0' && cb <= '9';

                if (da && db)
                {
                    int za = ia;
                    while (ia < na && a[ia] == '0') ia++;
                    int sa = ia;
                    while (ia < na && a[ia] >= '0' && a[ia] <= '9') ia++;

                    int zb = ib;
                    while (ib < nb && b[ib] == '0') ib++;
                    int sb = ib;
                    while (ib < nb && b[ib] >= '0' && b[ib] <= '9') ib++;

                    int lenA = ia - sa;
                    int lenB = ib - sb;
                    if (lenA != lenB) return lenA < lenB ? -1 : 1;

                    for (int k = 0; k < lenA; k++)
                    {
                        char d1 = a[sa + k];
                        char d2 = b[sb + k];
                        if (d1 != d2) return d1 < d2 ? -1 : 1;
                    }

                    int leadZerosA = sa - za;
                    int leadZerosB = sb - zb;
                    if (leadZerosA != leadZerosB) return leadZerosA > leadZerosB ? -1 : 1;
                }
                else
                {
                    char ua = char.ToUpperInvariant(ca);
                    char ub = char.ToUpperInvariant(cb);
                    if (ua != ub) return ua < ub ? -1 : 1;
                    ia++;
                    ib++;
                }
            }

            if (ia < na) return 1;
            if (ib < nb) return -1;
            return 0;
        }
    }

    public static class FuzzySearchEngine
    {
        // Exact 23 GB2312 Level-1 alphabetical Pinyin initial boundaries (B0A1..D7F9)
        private static readonly int[] LetterBounds = new int[]
        {
            -20319, -20283, -19775, -19218, -18710, -18526, -18239, -17922,
            -17417, -16474, -16212, -15640, -15165, -14922, -14914, -14630,
            -14149, -14090, -13318, -12838, -12556, -11847, -11055
        };

        private static readonly char[] LetterChars = new char[]
        {
            'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h',
            'j', 'k', 'l', 'm', 'n', 'o', 'p', 'q',
            'r', 's', 't', 'w', 'x', 'y', 'z'
        };

        private static Encoding _gbk;
        private static Encoding GetGbk()
        {
            if (_gbk == null)
            {
                try { _gbk = Encoding.GetEncoding(936); }
                catch { _gbk = Encoding.UTF8; }
            }
            return _gbk;
        }

        public static string GetPinyinInitials(string text)
        {
            if (string.IsNullOrEmpty(text)) return "";
            Encoding gbk = GetGbk();
            StringBuilder sb = new StringBuilder(text.Length);
            for (int i = 0; i < text.Length; i++)
            {
                char ch = text[i];
                if (ch < 128)
                {
                    sb.Append(char.ToLowerInvariant(ch));
                }
                else
                {
                    byte[] bytes = gbk.GetBytes(new char[] { ch });
                    if (bytes.Length == 2)
                    {
                        int code = bytes[0] * 256 + bytes[1] - 65536;
                        char py = LookupInitial(code);
                        sb.Append(py != '\0' ? py : char.ToLowerInvariant(ch));
                    }
                    else
                    {
                        sb.Append(char.ToLowerInvariant(ch));
                    }
                }
            }
            return sb.ToString();
        }

        private static char LookupInitial(int code)
        {
            if (code < -20319 || code > -10247) return '\0';
            for (int i = LetterBounds.Length - 1; i >= 0; i--)
            {
                if (LetterBounds[i] <= code)
                {
                    return LetterChars[i];
                }
            }
            return '\0';
        }

        /// <summary>
        /// Exact search score (>0 means match; supports space-separated AND tokens).
        /// </summary>
        public static int ScoreExact(string target, string query)
        {
            if (string.IsNullOrEmpty(query)) return 100;
            if (string.IsNullOrEmpty(target)) return 0;

            string lowerTarget = target.ToLowerInvariant();
            string[] tokens = query.ToLowerInvariant().Split(new char[] { ' ' }, StringSplitOptions.RemoveEmptyEntries);
            if (tokens.Length == 0) return 100;

            int score = 100;
            for (int i = 0; i < tokens.Length; i++)
            {
                int idx = lowerTarget.IndexOf(tokens[i], StringComparison.Ordinal);
                if (idx < 0) return 0;
                if (idx == 0) score += 50;
                else score += Math.Max(5, 30 - idx);
            }
            return score;
        }

        /// <summary>
        /// Fuzzy search score (>0 means match): supports exact substring, subsequence jump-char match,
        /// Pinyin initials subsequence, and 1-char typo tolerance for tokens >= 4 chars.
        /// </summary>
        public static int ScoreFuzzy(string target, string query, string cachedInitials = null)
        {
            if (string.IsNullOrEmpty(query)) return 100;
            if (string.IsNullOrEmpty(target)) return 0;

            string lowerTarget = target.ToLowerInvariant();
            string initials = cachedInitials ?? GetPinyinInitials(target);
            string[] tokens = query.ToLowerInvariant().Split(new char[] { ' ' }, StringSplitOptions.RemoveEmptyEntries);
            if (tokens.Length == 0) return 100;

            int totalScore = 0;
            for (int i = 0; i < tokens.Length; i++)
            {
                string tok = tokens[i];
                int tokScore = ScoreSingleTokenFuzzy(lowerTarget, initials, tok);
                if (tokScore <= 0) return 0;
                totalScore += tokScore;
            }
            return totalScore;
        }

        private static int ScoreSingleTokenFuzzy(string lowerTarget, string initials, string tok)
        {
            // 1. Direct substring match (highest priority)
            int directIdx = lowerTarget.IndexOf(tok, StringComparison.Ordinal);
            if (directIdx >= 0)
            {
                return 200 + (directIdx == 0 ? 60 : Math.Max(0, 40 - directIdx));
            }

            // 2. Pinyin initials substring match
            int pyIdx = initials.IndexOf(tok, StringComparison.Ordinal);
            if (pyIdx >= 0)
            {
                return 160 + (pyIdx == 0 ? 40 : Math.Max(0, 25 - pyIdx));
            }

            // 3. Subsequence match on target characters
            int subseqScore = SubsequenceScore(lowerTarget, tok);
            if (subseqScore > 0) return 90 + subseqScore;

            // 4. Subsequence match on Pinyin initials
            int pySubseq = SubsequenceScore(initials, tok);
            if (pySubseq > 0) return 70 + pySubseq;

            // 5. 1-edit typo tolerance for tokens >= 4 chars
            if (tok.Length >= 4 && HasBoundedEditSubstring(lowerTarget, tok, 1))
            {
                return 55;
            }

            return 0;
        }

        private static int SubsequenceScore(string hay, string needle)
        {
            if (needle.Length > hay.Length) return 0;
            int hi = 0;
            int ni = 0;
            int consecutiveBonus = 0;
            int prevMatch = -2;

            while (hi < hay.Length && ni < needle.Length)
            {
                if (hay[hi] == needle[ni])
                {
                    if (hi == prevMatch + 1) consecutiveBonus += 12;
                    else if (hi == 0 || hay[hi - 1] == '_' || hay[hi - 1] == '-' || hay[hi - 1] == ' ' || hay[hi - 1] == '.')
                        consecutiveBonus += 8;
                    prevMatch = hi;
                    ni++;
                }
                hi++;
            }

            if (ni < needle.Length) return 0;
            int compactness = Math.Max(1, 30 - (prevMatch - needle.Length));
            return compactness + consecutiveBonus;
        }

        private static bool HasBoundedEditSubstring(string hay, string needle, int maxDist)
        {
            int n = needle.Length;
            if (hay.Length < n - maxDist) return false;
            for (int start = 0; start <= hay.Length - (n - maxDist); start++)
            {
                for (int len = Math.Max(1, n - maxDist); len <= Math.Min(hay.Length - start, n + maxDist); len++)
                {
                    if (EditDistanceAtMost(hay, start, len, needle, maxDist)) return true;
                }
            }
            return false;
        }

        private static bool EditDistanceAtMost(string hay, int start, int len, string needle, int maxDist)
        {
            int m = needle.Length;
            int[] prev = new int[m + 1];
            int[] curr = new int[m + 1];
            for (int j = 0; j <= m; j++) prev[j] = j;

            for (int i = 1; i <= len; i++)
            {
                curr[0] = i;
                int rowMin = curr[0];
                char hc = hay[start + i - 1];
                for (int j = 1; j <= m; j++)
                {
                    int cost = (hc == needle[j - 1]) ? 0 : 1;
                    int del = prev[j] + 1;
                    int ins = curr[j - 1] + 1;
                    int sub = prev[j - 1] + cost;
                    int v = del < ins ? (del < sub ? del : sub) : (ins < sub ? ins : sub);
                    curr[j] = v;
                    if (v < rowMin) rowMin = v;
                }
                if (rowMin > maxDist) return false;
                int[] tmp = prev;
                prev = curr;
                curr = tmp;
            }
            return prev[m] <= maxDist;
        }
    }
}
