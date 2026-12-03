using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Windows.Forms;
using Microsoft.Win32;
using LanMediaServer.Core;
using LanMediaServer.Discovery;
using LanMediaServer.Media;
using LanMediaServer.Net;
using LanMediaServer.Storage;

namespace LanMediaServer.Ui
{
    public sealed class TrayMainForm : Form
    {
        private readonly int _httpPort;
        private PictureBox _qrBox;
        private Label _lblAddress;
        private Label _lblStatus;
        private ListBox _lstPaths;
        private CheckBox _chkAutoStart;
        private CheckBox _chkRestrict;
        private TextBox _txtLog;
        private NotifyIcon _trayIcon;
        private Timer _uiTimer;
        private bool _allowExit;
        private Icon _appIcon;

        private const string AutoRunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        private const string AutoRunValueName = "LanMediaBrowserServer";

        public TrayMainForm(int httpPort, bool startMinimized)
        {
            _httpPort = httpPort;
            Text = "风风影影 V1.0 · 电脑伴侣端";
            Size = new Size(820, 540);
            MinimumSize = new Size(780, 500);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Color.FromArgb(15, 19, 28);
            ForeColor = Color.FromArgb(236, 242, 250);
            Font = new Font("Microsoft YaHei UI", 9.5f, FontStyle.Regular);
            AllowDrop = true;

            _appIcon = BuildDynamicIcon();
            Icon = _appIcon;

            BuildLayout();
            SetupTray();

            DragEnter += OnFormDragEnter;
            DragDrop += OnFormDragDrop;
            PathRegistry.OnChanged += delegate { if (IsHandleCreated) BeginInvoke((Action)RefreshPathsList); };
            Log.OnUiLog += delegate(string line)
            {
                if (IsHandleCreated && !_allowExit)
                {
                    try { BeginInvoke((Action<string>)AppendLogLine, line); } catch { }
                }
            };

            RefreshQrAndAddress();
            RefreshPathsList();

            _uiTimer = new Timer();
            _uiTimer.Interval = 2500;
            _uiTimer.Tick += delegate { RefreshLiveStatus(); };
            _uiTimer.Start();

            if (startMinimized)
            {
                WindowState = FormWindowState.Minimized;
                ShowInTaskbar = false;
                Load += delegate { Hide(); };
            }
        }

        private void BuildLayout()
        {
            // Left card: QR code + LAN URL + Status
            Panel leftPanel = new Panel();
            leftPanel.Location = new Point(18, 18);
            leftPanel.Size = new Size(275, 465);
            leftPanel.BackColor = Color.FromArgb(23, 29, 42);
            Controls.Add(leftPanel);

            Label lblQrTitle = new Label();
            lblQrTitle.Text = "📲 三星手机同 Wi-Fi 扫码装包";
            lblQrTitle.Font = new Font("Microsoft YaHei UI", 10.5f, FontStyle.Bold);
            lblQrTitle.ForeColor = Color.FromArgb(56, 189, 248);
            lblQrTitle.Location = new Point(18, 16);
            lblQrTitle.Size = new Size(240, 26);
            leftPanel.Controls.Add(lblQrTitle);

            _qrBox = new PictureBox();
            _qrBox.Location = new Point(37, 50);
            _qrBox.Size = new Size(200, 200);
            _qrBox.SizeMode = PictureBoxSizeMode.Zoom;
            _qrBox.BackColor = Color.White;
            leftPanel.Controls.Add(_qrBox);

            _lblAddress = new Label();
            _lblAddress.Location = new Point(14, 260);
            _lblAddress.Size = new Size(246, 46);
            _lblAddress.Font = new Font("Consolas", 9.5f, FontStyle.Bold);
            _lblAddress.ForeColor = Color.FromArgb(226, 232, 240);
            _lblAddress.TextAlign = ContentAlignment.MiddleCenter;
            leftPanel.Controls.Add(_lblAddress);

            _lblStatus = new Label();
            _lblStatus.Location = new Point(14, 310);
            _lblStatus.Size = new Size(246, 44);
            _lblStatus.ForeColor = Color.FromArgb(74, 222, 128);
            _lblStatus.TextAlign = ContentAlignment.MiddleCenter;
            _lblStatus.Text = "● 自动发现信标运行中\n安装 App 后打开即自动连接";
            leftPanel.Controls.Add(_lblStatus);

            Button btnFirewall = CreateFlatButton("🛡 一键放行局域网防火墙", new Point(22, 365), new Size(230, 36), Color.FromArgb(37, 99, 235));
            btnFirewall.Click += delegate { AddWindowsFirewallRule(); };
            leftPanel.Controls.Add(btnFirewall);

            Button btnOpenWeb = CreateFlatButton("🌐 本机浏览器打开安装页", new Point(22, 405), new Size(230, 30), Color.FromArgb(38, 49, 68));
            btnOpenWeb.Click += delegate
            {
                try { Process.Start("http://127.0.0.1:" + _httpPort + "/"); } catch { }
            };
            leftPanel.Controls.Add(btnOpenWeb);

            Button btnPrewarm = CreateFlatButton("🔇 手动空闲预热缩略图 (可暂停)", new Point(22, 440), new Size(230, 30), Color.FromArgb(30, 41, 59));
            btnPrewarm.Click += delegate
            {
                ThumbPrewarmer.ToggleManualFullPrewarm();
                RefreshLiveStatus();
            };
            leftPanel.Controls.Add(btnPrewarm);

            // Right top: Quick Access Paths
            Panel rightPanel = new Panel();
            rightPanel.Location = new Point(308, 18);
            rightPanel.Size = new Size(478, 305);
            rightPanel.BackColor = Color.FromArgb(23, 29, 42);
            rightPanel.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            Controls.Add(rightPanel);

            Label lblPathsTitle = new Label();
            lblPathsTitle.Text = "⚡ 电脑快捷访问路径（支持直接拖入文件夹，手机端亦可直接添加）";
            lblPathsTitle.Font = new Font("Microsoft YaHei UI", 9.5f, FontStyle.Bold);
            lblPathsTitle.Location = new Point(16, 14);
            lblPathsTitle.Size = new Size(446, 24);
            rightPanel.Controls.Add(lblPathsTitle);

            _lstPaths = new ListBox();
            _lstPaths.Location = new Point(16, 44);
            _lstPaths.Size = new Size(446, 165);
            _lstPaths.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            _lstPaths.BackColor = Color.FromArgb(14, 18, 27);
            _lstPaths.ForeColor = Color.FromArgb(226, 232, 240);
            _lstPaths.BorderStyle = BorderStyle.FixedSingle;
            _lstPaths.HorizontalScrollbar = true;
            rightPanel.Controls.Add(_lstPaths);

            Button btnAddDir = CreateFlatButton("＋ 添加电脑目录", new Point(16, 218), new Size(140, 34), Color.FromArgb(14, 165, 233));
            btnAddDir.Click += OnAddFolderClick;
            rightPanel.Controls.Add(btnAddDir);

            Button btnRemoveDir = CreateFlatButton("移除选中路径", new Point(166, 218), new Size(125, 34), Color.FromArgb(51, 65, 85));
            btnRemoveDir.Click += OnRemoveFolderClick;
            rightPanel.Controls.Add(btnRemoveDir);

            Button btnOpenCache = CreateFlatButton("打开缓存目录", new Point(301, 218), new Size(161, 34), Color.FromArgb(38, 49, 68));
            btnOpenCache.Click += delegate
            {
                try { Process.Start("explorer.exe", AppConfig.BaseDataDir); } catch { }
            };
            rightPanel.Controls.Add(btnOpenCache);

            _chkAutoStart = new CheckBox();
            _chkAutoStart.Text = "开机静默自启（托盘常驻）";
            _chkAutoStart.Location = new Point(18, 264);
            _chkAutoStart.Size = new Size(210, 26);
            _chkAutoStart.Checked = IsAutoStartEnabled();
            _chkAutoStart.CheckedChanged += delegate { SetAutoStart(_chkAutoStart.Checked); };
            rightPanel.Controls.Add(_chkAutoStart);

            _chkRestrict = new CheckBox();
            _chkRestrict.Text = "仅允许访问上方快捷列表目录";
            _chkRestrict.Location = new Point(238, 264);
            _chkRestrict.Size = new Size(225, 26);
            _chkRestrict.Checked = AppConfig.Current.RestrictToQuickPaths;
            _chkRestrict.CheckedChanged += delegate
            {
                AppConfig.Current.RestrictToQuickPaths = _chkRestrict.Checked;
                AppConfig.Current.Save();
            };
            rightPanel.Controls.Add(_chkRestrict);

            // Right bottom: Live Log
            _txtLog = new TextBox();
            _txtLog.Location = new Point(308, 336);
            _txtLog.Size = new Size(478, 147);
            _txtLog.Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right;
            _txtLog.Multiline = true;
            _txtLog.ReadOnly = true;
            _txtLog.ScrollBars = ScrollBars.Vertical;
            _txtLog.BackColor = Color.FromArgb(11, 14, 21);
            _txtLog.ForeColor = Color.FromArgb(148, 163, 184);
            _txtLog.BorderStyle = BorderStyle.FixedSingle;
            _txtLog.Font = new Font("Consolas", 8.5f);
            Controls.Add(_txtLog);
        }

        private static Button CreateFlatButton(string text, Point loc, Size size, Color bg)
        {
            Button b = new Button();
            b.Text = text;
            b.Location = loc;
            b.Size = size;
            b.FlatStyle = FlatStyle.Flat;
            b.FlatAppearance.BorderSize = 0;
            b.BackColor = bg;
            b.ForeColor = Color.White;
            b.Cursor = Cursors.Hand;
            return b;
        }

        private void SetupTray()
        {
            ContextMenuStrip menu = new ContextMenuStrip();
            menu.Items.Add("打开控制台", null, delegate { ShowFromTray(); });
            menu.Items.Add("刷新二维码与网卡地址", null, delegate { RefreshQrAndAddress(); });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("彻底退出服务", null, delegate
            {
                _allowExit = true;
                _trayIcon.Visible = false;
                Application.Exit();
            });

            _trayIcon = new NotifyIcon();
            _trayIcon.Icon = _appIcon;
            _trayIcon.Text = "风风影影 V1.0 电脑伴侣端 (端口 " + _httpPort + ")";
            _trayIcon.ContextMenuStrip = menu;
            _trayIcon.Visible = true;
            _trayIcon.DoubleClick += delegate { ShowFromTray(); };
        }

        private void ShowFromTray()
        {
            Show();
            ShowInTaskbar = true;
            WindowState = FormWindowState.Normal;
            Activate();
        }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            if (!_allowExit && e.CloseReason == CloseReason.UserClosing)
            {
                e.Cancel = true;
                Hide();
                ShowInTaskbar = false;
                _trayIcon.ShowBalloonTip(1500, "风风影影 V1.0 已最小化到托盘", "手机同 Wi-Fi 可随时自动连接访问视频与图片。", ToolTipIcon.Info);
                return;
            }
            if (_trayIcon != null) _trayIcon.Visible = false;
            base.OnFormClosing(e);
        }

        private void RefreshQrAndAddress()
        {
            List<string> ips = LanBeacon.GetRankedLanIPv4Addresses();
            string primaryIp = ips.Count > 0 ? ips[0] : "127.0.0.1";
            string url = "http://" + primaryIp + ":" + _httpPort + "/";
            _lblAddress.Text = url + (ips.Count > 1 ? ("\n备选: " + ips[1] + ":" + _httpPort) : "\n同 Wi-Fi 打开 App 自动秒连");
            try
            {
                Image old = _qrBox.Image;
                _qrBox.Image = QrGenerator.RenderQrBitmap(url, 200);
                if (old != null) old.Dispose();
            }
            catch { }
        }

        private void RefreshLiveStatus()
        {
            int devCount = HttpServer.GetRecentDeviceCount();
            int cached = ThumbnailService.CachedDiskCount;
            int queued = ThumbPrewarmer.QueuedCount;
            string prewarmStr = queued > 0 ? ("低噪预热剩余 " + queued + " 项") : "机械盘静音护盘待机";
            _lblStatus.Text = string.Format("● 服务正常 | 活跃手机: {0} 台\nC盘固态缓存: {1} 张 ({2})",
                devCount, cached, prewarmStr);
        }

        private void RefreshPathsList()
        {
            _lstPaths.Items.Clear();
            List<QuickPathEntry> all = PathRegistry.GetAll();
            for (int i = 0; i < all.Count; i++)
            {
                _lstPaths.Items.Add("[" + all[i].alias + "]  " + all[i].path);
            }
        }

        private void OnAddFolderClick(object sender, EventArgs e)
        {
            using (FolderBrowserDialog dlg = new FolderBrowserDialog())
            {
                dlg.Description = "选择要添加到手机快捷访问列表的电脑文件夹";
                if (dlg.ShowDialog(this) == DialogResult.OK && !string.IsNullOrEmpty(dlg.SelectedPath))
                {
                    PathRegistry.AddOrUpdate(dlg.SelectedPath, null, false);
                    Log.Info("已添加快捷路径: " + dlg.SelectedPath);
                }
            }
        }

        private void OnRemoveFolderClick(object sender, EventArgs e)
        {
            int idx = _lstPaths.SelectedIndex;
            List<QuickPathEntry> all = PathRegistry.GetAll();
            if (idx >= 0 && idx < all.Count)
            {
                PathRegistry.Remove(all[idx].id);
                Log.Info("已移除快捷路径: " + all[idx].path);
            }
        }

        private void OnFormDragEnter(object sender, DragEventArgs e)
        {
            if (e.Data.GetDataPresent(DataFormats.FileDrop))
                e.Effect = DragDropEffects.Copy;
        }

        private void OnFormDragDrop(object sender, DragEventArgs e)
        {
            string[] dropped = e.Data.GetData(DataFormats.FileDrop) as string[];
            if (dropped == null) return;
            for (int i = 0; i < dropped.Length; i++)
            {
                if (Directory.Exists(dropped[i]))
                {
                    PathRegistry.AddOrUpdate(dropped[i], null, false);
                    Log.Info("拖拽添加快捷路径: " + dropped[i]);
                }
            }
        }

        private void AppendLogLine(string line)
        {
            if (_txtLog.TextLength > 12000) _txtLog.Clear();
            _txtLog.AppendText(line + Environment.NewLine);
        }

        private static void AddWindowsFirewallRule()
        {
            try
            {
                string exePath = Application.ExecutablePath;
                string cmd = string.Format(
                    "/c netsh advfirewall firewall delete rule name=\"LanMediaBrowserServer\" >nul 2>&1 & " +
                    "netsh advfirewall firewall add rule name=\"LanMediaBrowserServer\" dir=in action=allow program=\"{0}\" enable=yes profile=private,public",
                    exePath);
                ProcessStartInfo psi = new ProcessStartInfo("cmd.exe", cmd);
                psi.Verb = "runas";
                psi.WindowStyle = ProcessWindowStyle.Hidden;
                Process p = Process.Start(psi);
                if (p != null) p.WaitForExit(5000);
                Log.Info("已成功写入 Windows 局域网防火墙放行规则！");
                MessageBox.Show("已成功放行局域网防火墙，三星手机在同一 Wi-Fi 下可直接自动发现连接！", "防火墙已放行", MessageBoxButtons.OK, MessageBoxIcon.Information);
            }
            catch (Exception ex)
            {
                Log.Warn("防火墙放行取消或失败: " + ex.Message);
            }
        }

        private static bool IsAutoStartEnabled()
        {
            try
            {
                using (RegistryKey rk = Registry.CurrentUser.OpenSubKey(AutoRunKey, false))
                {
                    if (rk == null) return false;
                    object v = rk.GetValue(AutoRunValueName);
                    return v != null && v.ToString().Length > 0;
                }
            }
            catch { return false; }
        }

        private static void SetAutoStart(bool enable)
        {
            try
            {
                using (RegistryKey rk = Registry.CurrentUser.OpenSubKey(AutoRunKey, true))
                {
                    if (rk == null) return;
                    if (enable)
                        rk.SetValue(AutoRunValueName, "\"" + Application.ExecutablePath + "\" --minimized");
                    else
                        rk.DeleteValue(AutoRunValueName, false);
                }
            }
            catch { }
        }

        private static Icon BuildDynamicIcon()
        {
            try
            {
                Icon assoc = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
                if (assoc != null) return assoc;
            }
            catch { }
            using (Bitmap bmp = new Bitmap(32, 32))
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.Clear(Color.FromArgb(6, 7, 10));
                using (Pen p = new Pen(Color.FromArgb(220, 248, 250, 252), 1.8f))
                {
                    g.DrawEllipse(p, 5, 9, 13, 13);
                    g.DrawEllipse(p, 14, 9, 13, 13);
                }
                return Icon.FromHandle(bmp.GetHicon());
            }
        }
    }
}
