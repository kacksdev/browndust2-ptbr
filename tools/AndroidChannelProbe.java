import com.kacks.bd2ptbr.core.Bundle;
import com.kacks.bd2ptbr.core.Client;
import com.kacks.bd2ptbr.core.ContractKt;
import com.kacks.bd2ptbr.core.DownloadPolicy;
import com.kacks.bd2ptbr.core.Manifest;
import com.kacks.bd2ptbr.core.SignatureGuard;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.json.JSONObject;

/** Uses the actual release-compiled core classes against the staged Android files. */
public final class AndroidChannelProbe {
    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
    public static void main(String[] args) throws Exception {
        check(args.length == 4, "distribution-root previous-production-proof current-proof report required");
        Path root = Path.of(args[0]);
        JSONObject feed = new JSONObject(Files.readString(root.resolve("Canais/updates/android/stable.json")));
        JSONObject previous = new JSONObject(Files.readString(Path.of(args[1])));
        JSONObject proof = new JSONObject(Files.readString(Path.of(args[2])));
        check(feed.getInt("schema") == 1 && feed.getString("platform").equals("android"), "Android channel schema");
        check(feed.getJSONArray("releases").length() == 1, "One initial Android catalog expected");
        JSONObject release = feed.getJSONArray("releases").getJSONObject(0);
        JSONObject app = feed.getJSONObject("launcher");
        DownloadPolicy.INSTANCE.validate("https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/android/stable.json", true, false, false);
        DownloadPolicy.INSTANCE.validate(release.getString("url"), false, false, false);
        DownloadPolicy.INSTANCE.validate(app.getString("url"), false, false, false);
        File payload = root.resolve("Arquivos-publicos/BD2PTBR-Android-0.5.5.zip").toFile();
        File apk = root.resolve("Arquivos-publicos/BD2PTBR-Android.apk").toFile();
        check(payload.length() == release.getLong("bytes") && ContractKt.sha(payload).equals(release.getString("sha256")), "Mod download metadata");
        check(apk.length() == app.getLong("bytes") && ContractKt.sha(apk).equals(app.getString("sha256")), "APK download metadata");
        try (Bundle bundle = Bundle.Companion.open(payload)) {
            Manifest manifest = bundle.getManifest();
            Client advertised = Client.Companion.parse(release.getJSONArray("clients").getJSONObject(0));
            check(advertised.equals(manifest.getClient()), "Game identity differs from payload");
            check(release.getString("modVersion").equals(manifest.getModVersion()), "Mod version differs");
            check(release.getString("minimumLauncherVersion").equals(manifest.getMinimum()), "Minimum version differs");
            check(ContractKt.compareVersions(app.getString("version"), manifest.getMinimum()) >= 0, "Launcher below payload minimum");
            check(manifest.getSources().size() == 90, "Frozen source scope changed");
        }
        check(app.getString("version").equals(proof.getString("versionName")), "APK version differs from build");
        check(app.getString("packageName").equals("com.kacks.bd2ptbr"), "Production package expected");
        SignatureGuard.INSTANCE.validate(previous.getString("packageName"), proof.getString("packageName"), app.getString("packageName"),
            previous.getLong("versionCode"), proof.getLong("versionCode"), app.getLong("versionCode"),
            Collections.singleton(previous.getString("signerSha256")), Collections.singleton(proof.getString("signerSha256")), app.getString("signerSha256"));
        boolean rejected = false;
        try {
            SignatureGuard.INSTANCE.validate("com.kacks.bd2ptbr.qa", proof.getString("packageName"), app.getString("packageName"),
                previous.getLong("versionCode"), proof.getLong("versionCode"), app.getLong("versionCode"),
                Collections.singleton(previous.getString("signerSha256")), Collections.singleton(proof.getString("signerSha256")), app.getString("signerSha256"));
        } catch (Exception expected) { rejected = true; }
        check(rejected, "Evaluation package must not silently migrate to production");
        Path report = Path.of(args[3]); check(!Files.exists(report), "Preserve previous evidence");
        Files.writeString(report, new JSONObject().put("passed", true).put("releaseCompiledCore", true)
            .put("payloadSources", 90).put("productionIdentityPreserved", true).put("qaIdentityMismatchRejected", true)
            .put("networkUsed", false).put("gameWritten", false).put("published", false).toString(2) + "\n");
        System.out.println("PASS: release core validated Android feed, payload, URLs, minimum version, and production signing identity.");
    }
}
