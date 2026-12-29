using Microsoft.Win32;
using System;
using System.Diagnostics;
using System.IO;

namespace BD2PTBR.Installer
{
    internal static class LauncherProtocol
    {
        internal const string Scheme = "bd2ptbr";
        private const string Owner = "br.com.bd2ptbr.launcher";
        internal static string CreateCommand(string executable)
        {
            if (string.IsNullOrWhiteSpace(executable) || executable.IndexOfAny(new[] { '"', '\r', '\n', '\0' }) >= 0 ||
                !Path.IsPathRooted(executable) || !string.Equals(Path.GetExtension(executable), ".exe", StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("Caminho inválido do atualizador.");
            // Ignore the incoming URI. It can only open the UI and check updates;
            // no URL-controlled path or command-line operation is forwarded.
            return "\"" + Path.GetFullPath(executable) + "\" --check-updates";
        }
        internal static ProcessStartInfo CreateStartInfo(string command)
        {
            const string suffix = "\" --check-updates";
            if (string.IsNullOrWhiteSpace(command) || !command.StartsWith("\"", StringComparison.Ordinal) ||
                !command.EndsWith(suffix, StringComparison.Ordinal))
                throw new InvalidDataException("Atalho do launcher inválido.");
            var executable = command.Substring(1, command.Length - suffix.Length - 1);
            if (!string.Equals(CreateCommand(executable), command, StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("Atalho do launcher divergente.");
            return new ProcessStartInfo(executable, "--check-updates --wait-for-game-exit") {
                UseShellExecute = false, WorkingDirectory = Path.GetDirectoryName(executable)
            };
        }
        internal static ProcessStartInfo RegisteredStartInfo()
        {
            using (var key = Registry.CurrentUser.OpenSubKey(@"Software\Classes\" + Scheme)) {
                if (key == null || !string.Equals(key.GetValue("BD2PTBR.Owner") as string, Owner, StringComparison.Ordinal))
                    throw new InvalidOperationException("Abra o launcher uma vez para registrar seu local.");
                using (var open = key.OpenSubKey(@"shell\open\command")) {
                    var info = CreateStartInfo(open?.GetValue("") as string);
                    if (!File.Exists(info.FileName)) throw new FileNotFoundException("O launcher foi movido. Abra-o novamente para atualizar o atalho.");
                    return info;
                }
            }
        }
        internal static bool RegisterCurrentExecutable()
        {
            var executable = Process.GetCurrentProcess().MainModule.FileName;
            if (!File.Exists(executable)) return false;
            var command = CreateCommand(executable);
            using (var existing = Registry.CurrentUser.OpenSubKey(@"Software\Classes\" + Scheme))
            {
                if (existing != null && !string.Equals(existing.GetValue("BD2PTBR.Owner") as string, Owner, StringComparison.Ordinal)) return false;
            }
            using (var protocol = Registry.CurrentUser.CreateSubKey(@"Software\Classes\" + Scheme))
            {
                protocol.SetValue("", "URL:BD2 PT-BR — atualizações");
                protocol.SetValue("URL Protocol", "");
                protocol.SetValue("BD2PTBR.Owner", Owner);
                using (var icon = protocol.CreateSubKey("DefaultIcon")) icon.SetValue("", "\"" + executable + "\",0");
                using (var open = protocol.CreateSubKey(@"shell\open\command")) open.SetValue("", command);
            }
            return true;
        }
    }
}
