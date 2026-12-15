using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("NCM Breaker")]
[assembly: AssemblyProduct("NCM Breaker")]

static partial class Launcher {
    static readonly string App = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "app");
    static readonly string Folder = Path.Combine(App, "bin-" + Id.Substring(0, 12));
    static readonly string Payload = Path.Combine(App, "NcmBreaker.7z");

    static string Hash(Stream input) {
        using (var sha = SHA256.Create())
            return BitConverter.ToString(sha.ComputeHash(input)).Replace("-", "").ToLowerInvariant();
    }

    // Framework ProcessStartInfo accepts one Windows command line, not an argument list.
    static string Quote(string value) {
        var result = new StringBuilder("\"");
        int slashes = 0;
        foreach (char c in value) {
            if (c == '\\') { slashes++; continue; }
            result.Append('\\', c == '"' ? slashes * 2 + 1 : slashes).Append(c);
            slashes = 0;
        }
        return result.Append('\\', slashes * 2).Append('"').ToString();
    }

    static bool Ready(string folder, bool full) {
        if (!Directory.Exists(folder)) return false;
        using (var manifest = new StreamReader(Assembly.GetExecutingAssembly().GetManifestResourceStream("contents"))) {
            string line;
            while ((line = manifest.ReadLine()) != null) {
                var info = line.Split('|');
                var file = new FileInfo(Path.Combine(folder, info[0]));
                if (!file.Exists || file.Length != long.Parse(info[1])) return false;
                if (full) {
                    using (var input = file.OpenRead()) {
                        if (Hash(input) != info[2]) return false;
                    }
                }
            }
        }
        return true;
    }

    static int Run(string exe, string args, string cwd) {
        var info = new ProcessStartInfo(exe, args);
        info.WorkingDirectory = cwd;
        info.UseShellExecute = false;
        info.CreateNoWindow = true;
        using (var proc = Process.Start(info)) {
            proc.WaitForExit();
            return proc.ExitCode;
        }
    }

    static void Expand() {
        var tar = Path.Combine(Environment.SystemDirectory, "tar.exe");
        if (!File.Exists(tar)) throw new IOException("未找到 Windows 自带的 tar.exe，无法解压运行环境。请使用通用 JAR 版。");
        if (!File.Exists(Payload)) throw new IOException("缺少程序压缩包。请将下载的 ZIP 完整解压到可写目录后再启动。");
        string stage = Folder + ".tmp";
        using (var input = new FileStream(Payload, FileMode.Open, FileAccess.Read, FileShare.Read)) {
            if (Hash(input) != Id) throw new IOException("程序压缩包校验失败，请重新解压完整的 ZIP。");
            // A previous extractor can still be finishing after the launcher was interrupted.
            if (Directory.Exists(stage)) {
                for (int i = 0; i < 30 && !Ready(stage, false); i++) Thread.Sleep(100);
            }
            if (!Ready(stage, true)) {
                Directory.CreateDirectory(stage);
                if (Run(tar, @"-xf ..\NcmBreaker.7z", stage) != 0 || !Ready(stage, true))
                    throw new IOException("无法解压运行环境，请检查磁盘空间和目录写入权限。");
            }
            if (Directory.Exists(Folder))
                Directory.Move(Folder, Folder + ".old-" + Guid.NewGuid().ToString("N"));
            Directory.Move(stage, Folder);
        }
    }

    static void Prepare(bool gui) {
        if (Ready(Folder, false)) return;
        using (var guard = new Mutex(false, @"Local\NcmBreaker-Prepare-" + Id)) {
            try {
                try { guard.WaitOne(); } catch (AbandonedMutexException) {}
                if (Ready(Folder, false)) return;
                if (!gui) { Expand(); return; }
                using (var form = new Form()) {
                    form.Text = "NCM Breaker";
                    form.Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
                    form.FormBorderStyle = FormBorderStyle.FixedDialog;
                    form.ControlBox = false;
                    form.StartPosition = FormStartPosition.CenterScreen;
                    form.ClientSize = new Size(330, 82);
                    form.Controls.Add(new Label { Text = "正在准备运行环境，请稍候…", Dock = DockStyle.Fill,
                        TextAlign = ContentAlignment.MiddleCenter, Font = SystemFonts.MessageBoxFont });
                    form.Show();
                    form.Update();
                    Expand();
                }
            } finally { guard.ReleaseMutex(); }
        }
    }

    [STAThread]
    static int Main(string[] args) {
        bool gui = args.Length == 0 || (args.Length == 1 && args[0] == "--gui");
        try {
            Application.EnableVisualStyles();
            Prepare(gui);
            string exe = Path.Combine(Folder, "runtime", "bin", gui ? "javaw.exe" : "java.exe");
            var command = new StringBuilder(Quote("-Djpackage.app-path=" + Application.ExecutablePath));
            command.Append(" -Djpackage.app-version=" + Version + " -jar ").Append(Quote(Path.Combine(Folder, "ncm-breaker.jar")));
            foreach (var arg in args) command.Append(' ').Append(Quote(arg));
            return Run(exe, command.ToString(), Environment.CurrentDirectory);
        } catch (Exception ex) {
            if (gui) MessageBox.Show(ex.Message, "NCM Breaker", MessageBoxButtons.OK, MessageBoxIcon.Error);
            else Console.Error.WriteLine(ex.Message);
            return 1;
        }
    }
}
