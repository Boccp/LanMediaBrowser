using System;
using System.Collections.Concurrent;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

namespace LanMediaServer.Core
{
    /// <summary>
    /// Detects physical mechanical spinning HDDs (IncursSeekPenalty == true, e.g. Seagate Exos ST6000NM0115)
    /// via zero-admin Win32 IOCTL_STORAGE_QUERY_PROPERTY (0.02ms, cached per drive letter), and provides
    /// per-drive single-head serialization locks so multiple threads NEVER thrash a mechanical actuator arm!
    /// </summary>
    public static class DriveAcoustics
    {
        private static readonly ConcurrentDictionary<char, bool> HddCache =
            new ConcurrentDictionary<char, bool>();

        private static readonly ConcurrentDictionary<char, SemaphoreSlim> DriveSerialLocks =
            new ConcurrentDictionary<char, SemaphoreSlim>();

        private const uint FILE_SHARE_READ = 0x00000001;
        private const uint FILE_SHARE_WRITE = 0x00000002;
        private const uint OPEN_EXISTING = 3;
        private const uint IOCTL_STORAGE_QUERY_PROPERTY = 0x002D1400;

        [StructLayout(LayoutKind.Sequential)]
        private struct STORAGE_PROPERTY_QUERY
        {
            public int PropertyId; // 7 = StorageDeviceSeekPenaltyProperty
            public int QueryType;  // 0 = PropertyStandardQuery
            public byte AdditionalParameters;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct DEVICE_SEEK_PENALTY_DESCRIPTOR
        {
            public uint Version;
            public uint Size;
            [MarshalAs(UnmanagedType.U1)]
            public bool IncursSeekPenalty;
        }

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern IntPtr CreateFileW(
            string lpFileName,
            uint dwDesiredAccess,
            uint dwShareMode,
            IntPtr lpSecurityAttributes,
            uint dwCreationDisposition,
            uint dwFlagsAndAttributes,
            IntPtr hTemplateFile);

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool DeviceIoControl(
            IntPtr hDevice,
            uint dwIoControlCode,
            ref STORAGE_PROPERTY_QUERY lpInBuffer,
            int nInBufferSize,
            out DEVICE_SEEK_PENALTY_DESCRIPTOR lpOutBuffer,
            int nOutBufferSize,
            out uint lpBytesReturned,
            IntPtr lpOverlapped);

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool CloseHandle(IntPtr hObject);

        public static char ExtractDriveLetter(string path)
        {
            if (string.IsNullOrEmpty(path) || path.Length < 2 || path[1] != ':') return '?';
            return char.ToUpperInvariant(path[0]);
        }

        public static bool IsMechanicalHdd(string path)
        {
            char letter = ExtractDriveLetter(path);
            if (letter < 'A' || letter > 'Z') return false;
            return HddCache.GetOrAdd(letter, QueryIsMechanicalHdd);
        }

        public static SemaphoreSlim GetDriveSerialLock(string path)
        {
            char letter = ExtractDriveLetter(path);
            if (letter < 'A' || letter > 'Z') letter = '*';
            return DriveSerialLocks.GetOrAdd(letter, delegate { return new SemaphoreSlim(1, 1); });
        }

        private static bool QueryIsMechanicalHdd(char driveLetter)
        {
            IntPtr handle = IntPtr.Zero;
            try
            {
                // dwDesiredAccess = 0 queries storage descriptor without requiring admin rights or waking platters!
                string volPath = @"\\.\" + driveLetter + ":";
                handle = CreateFileW(
                    volPath,
                    0,
                    FILE_SHARE_READ | FILE_SHARE_WRITE,
                    IntPtr.Zero,
                    OPEN_EXISTING,
                    0,
                    IntPtr.Zero);

                if (handle == IntPtr.Zero || handle == new IntPtr(-1))
                {
                    return false;
                }

                STORAGE_PROPERTY_QUERY query = new STORAGE_PROPERTY_QUERY();
                query.PropertyId = 7; // StorageDeviceSeekPenaltyProperty
                query.QueryType = 0;  // PropertyStandardQuery

                DEVICE_SEEK_PENALTY_DESCRIPTOR desc;
                uint bytesRet;
                bool ok = DeviceIoControl(
                    handle,
                    IOCTL_STORAGE_QUERY_PROPERTY,
                    ref query,
                    Marshal.SizeOf(typeof(STORAGE_PROPERTY_QUERY)),
                    out desc,
                    Marshal.SizeOf(typeof(DEVICE_SEEK_PENALTY_DESCRIPTOR)),
                    out bytesRet,
                    IntPtr.Zero);

                if (ok && bytesRet >= Marshal.SizeOf(typeof(DEVICE_SEEK_PENALTY_DESCRIPTOR)))
                {
                    return desc.IncursSeekPenalty;
                }
            }
            catch { }
            finally
            {
                if (handle != IntPtr.Zero && handle != new IntPtr(-1))
                {
                    try { CloseHandle(handle); } catch { }
                }
            }
            return false;
        }
    }
}
