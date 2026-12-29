using System;
using System.IO;
using BD2PTBR;
using BD2PTBR.Installer;

internal static class Program
{
    private static int _passed;
    private static void Check(bool value, string name) { if (!value) throw new Exception(name); _passed++; }
    private static int Main()
    {
        Check(UpdateNoticePolicy.ShouldShow("0.4.0", "0.5.5", null), "New translation is offered");
        Check(!UpdateNoticePolicy.ShouldShow("0.4.0", "0.5.5", "0.5.5"), "Same version does not repeat");
        Check(!UpdateNoticePolicy.ShouldShow("0.5.5", "0.4.0", null), "Older translation is ignored");
        Check(!UpdateNoticePolicy.ShouldShow("0.5.5", "0.5.5", null), "Installed version is ignored");
        Check(UpdateNoticePolicy.ShouldShow("0.5.9", "0.5.10", "0.5.9"), "Version comparison is numeric");
        Check(!UpdateNoticePolicy.ShouldShow("bad", "0.5.5", null), "Invalid local version is rejected");
        var command = LauncherProtocol.CreateCommand(@"C:\Pasta com espaços\BD2PTBR.exe");
        Check(command == "\"C:\\Pasta com espaços\\BD2PTBR.exe\" --check-updates", "Portable path is quoted");
        Check(!command.Contains("%1"), "Incoming URI cannot inject arguments");
        foreach (var bad in new[] { "relative.exe", "C:\\bad\"file.exe", "C:\\file.cmd", "C:\\bad\nfile.exe" })
        {
            try { LauncherProtocol.CreateCommand(bad); throw new Exception("Unsafe command accepted"); }
            catch (InvalidDataException) { _passed++; }
        }
        var start = LauncherProtocol.CreateStartInfo(command);
        Check(start.FileName == @"C:\Pasta com espaços\BD2PTBR.exe", "Portable registered executable preserved");
        Check(start.Arguments == "--check-updates --wait-for-game-exit", "Fixed check/wait arguments only");
        Check(!start.UseShellExecute, "Readiness refers to the actual launcher process");
        Check(start.WorkingDirectory == @"C:\Pasta com espaços", "Launcher working directory follows its location");
        foreach (var bad in new[] { "relative.exe", command + " --headless", command + " & other.exe", "\"C:\\file.cmd\" --check-updates" }) {
            try { LauncherProtocol.CreateStartInfo(bad); throw new Exception("Unsafe registered command accepted"); }
            catch (InvalidDataException) { _passed++; }
        }
        Console.WriteLine("PASS: " + _passed + " notification/version/launcher-link checks; no registry or game files changed.");
        return 0;
    }
}
