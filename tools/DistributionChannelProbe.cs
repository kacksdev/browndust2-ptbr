// Read-only compatibility check against the actual shipped PC executables.
// HTTP responses come from the staged distribution, never a public test feed.
using System;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Reflection;
using System.Runtime.Serialization.Json;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

internal static class DistributionChannelProbe
{
    private const BindingFlags All = BindingFlags.Public | BindingFlags.NonPublic | BindingFlags.Instance | BindingFlags.Static;
    private const string FeedUrl = "https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/stable.json";
    private static string FeedFile, Assets;

    private sealed class StagedHttp : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellation)
        {
            cancellation.ThrowIfCancellationRequested();
            string path;
            if (request.RequestUri.AbsoluteUri == FeedUrl) path = FeedFile;
            else
            {
                if (request.RequestUri.Scheme != "https" || request.RequestUri.Host != "github.com" ||
                    !request.RequestUri.AbsolutePath.StartsWith("/kacksdev/browndust2-ptbr/releases/download/v0.5.5/", StringComparison.Ordinal))
                    throw new InvalidOperationException("Unexpected request; network fallback is prohibited");
                path = Path.Combine(Assets, Path.GetFileName(request.RequestUri.AbsolutePath));
            }
            if (!File.Exists(path)) throw new FileNotFoundException("Staged response unavailable", path);
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StreamContent(File.OpenRead(path)) });
        }
    }

    private static object Property(object value, string name) { return value.GetType().GetProperty(name, All).GetValue(value, null); }
    private static object Await(object task)
    {
        ((Task)task).GetAwaiter().GetResult();
        return Property(task, "Result");
    }
    private static string Hash(string file)
    {
        using (var input = File.OpenRead(file)) using (var hash = SHA256.Create())
            return BitConverter.ToString(hash.ComputeHash(input)).Replace("-", "").ToLowerInvariant();
    }
    private static void Check(bool condition, string message) { if (!condition) throw new InvalidOperationException(message); }

    private static void Run(string executable, string game, string output, bool previous)
    {
        var assembly = Assembly.LoadFile(Path.GetFullPath(executable));
        var type = assembly.GetType("BD2PTBR.Installer.UpdateService", true);
        var constructor = type.GetConstructor(All, null, new[] { typeof(HttpMessageHandler), typeof(string) }, null);
        Check(constructor != null, "Native isolated HTTP constructor unavailable; do not silently use the real network");
        var cache = Path.Combine(output, previous ? "previous-cache" : "current-cache");
        var service = constructor.Invoke(new object[] { new StagedHttp(), cache });
        try
        {
            var availability = Await(type.GetMethod("CheckAllAsync", All).Invoke(service,
                new object[] { previous ? null : game, CancellationToken.None }));
            var launcher = Property(availability, "Launcher");
            if (previous)
                Check(launcher != null && (string)Property(launcher, "version") == "0.3.2", "Previous launcher did not discover the new application");
            else
            {
                Check(launcher == null, "Current launcher must not offer an equal-version application");
                var mod = Property(availability, "Mod");
                Check(mod != null && (string)Property(mod, "modVersion") == "0.5.5", "Current launcher did not select translation 0.5.5");
                var options = Await(type.GetMethod("DownloadAsync", All).Invoke(service, new object[] { mod, game, null, CancellationToken.None }));
                var downloaded = (string)Property(options, "PayloadPath");
                Check(Hash(downloaded) == Hash(Path.Combine(Assets, "BD2PTBR-payload-0.5.5.zip")), "Native mod download differs from final payload");
            }
            if (previous)
            {
                var downloaded = (string)Await(type.GetMethod("DownloadLauncherAsync", All).Invoke(service,
                    new object[] { launcher, null, CancellationToken.None }));
                Check(Hash(downloaded) == Hash(Path.Combine(Assets, "BD2PTBR.exe")), "Previous launcher's native application download differs");
            }
        }
        finally { ((IDisposable)service).Dispose(); }
    }

    public static int Main(string[] args)
    {
        try
        {
            Check(args.Length == 6, "previous-exe current-exe feed assets game output required");
            FeedFile = Path.GetFullPath(args[2]); Assets = Path.GetFullPath(args[3]);
            var output = Path.GetFullPath(args[5]); Check(!Directory.Exists(output), "Preserve previous probe output");
            Directory.CreateDirectory(output);
            Run(args[0], args[4], output, true);
            Run(args[1], args[4], output, false);
            File.WriteAllText(Path.Combine(output, "result.json"),
                "{\"passed\":true,\"previousVersion\":\"0.3.1\",\"newLauncher\":\"0.3.2\",\"modVersion\":\"0.5.5\",\"nativeFeedAndDownload\":true,\"transport\":\"isolated staged HTTP responses\",\"liveGitHubDownloadTested\":false,\"gameWritten\":false,\"published\":false}\n", new UTF8Encoding(false));
            Console.WriteLine("PASS: previous launcher discovers/downloads 0.3.2; current launcher selects/downloads translation 0.5.5. No game writes or public network changes.");
            return 0;
        }
        catch (Exception error) { Console.Error.WriteLine(error.ToString()); return 1; }
    }
}
