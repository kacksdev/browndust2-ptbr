using System;
using System.Collections;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Text;
using System.Threading.Tasks;
using BepInEx;
using BepInEx.Logging;
using Newtonsoft.Json.Linq;
using TMPro;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace BD2PTBR;

// Optional UI, attached only to the actual touch-to-start label. No game-wide
// Update/OnGUI loop, asset replacement, automatic download or installation.
internal static class TitleUpdateNotice
{
    private const string FeedUrl = "https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/stable.json";
    private const string Profile = "bd2-mono-x64-source-bound-v1";
    private static bool _enabled;
    private static ManualLogSource _log;
    private static Task<string> _query;
    private static string _lastPresented;
    private static string _statePath;

    internal static void Initialize(ManualLogSource log)
    {
        _log = log;
        _statePath = Path.Combine(Paths.ConfigPath, "BD2PTBR", "update-notice.json");
        try {
            if (File.Exists(_statePath) && new FileInfo(_statePath).Length <= 4096)
                _lastPresented = JObject.Parse(File.ReadAllText(_statePath))["lastPresentedVersion"]?.Value<string>();
        } catch (Exception) { _lastPresented = null; }
        _enabled = true;
    }
    internal static void Disable() { _enabled = false; }
    internal static void Observe(TextMeshProUGUI title)
    {
        if (!_enabled || title == null || !title.isActiveAndEnabled || !title.gameObject.activeInHierarchy) return;
        var gate = title.GetComponent<TitleNoticeGate>();
        if (gate == null) gate = title.gameObject.AddComponent<TitleNoticeGate>();
        gate.Bind(title);
    }
    internal static bool Enabled => _enabled;
    internal static void Trace(string message) { _log?.LogInfo("Aviso opcional: " + message); }
    internal static Task<string> Query()
    {
        if (_query == null) _query = Task.Run(() => {
            try { return ReadOffer(); }
            catch (Exception error) { _log?.LogInfo("Aviso opcional indisponível: " + error.GetType().Name); return null; }
        });
        return _query;
    }
    internal static bool ClaimPresentation(string version)
    {
        if (!_enabled || !UpdateNoticePolicy.ShouldShow(Plugin.PluginVersion, version, _lastPresented)) return false;
        var temporary = _statePath + ".new-" + Guid.NewGuid().ToString("N");
        try {
            Directory.CreateDirectory(Path.GetDirectoryName(_statePath));
            File.WriteAllText(temporary, new JObject { ["schema"] = 1, ["lastPresentedVersion"] = version }.ToString(), new UTF8Encoding(false));
            if (File.Exists(_statePath)) File.Replace(temporary, _statePath, null); else File.Move(temporary, _statePath);
            _lastPresented = version;
            return true;
        } catch (Exception error) {
            _log?.LogInfo("Aviso opcional não exibido: " + error.GetType().Name);
            return false;
        } finally { try { if (File.Exists(temporary)) File.Delete(temporary); } catch (Exception) { } }
    }
    private static string ReadOffer()
    {
        string text;
#if BD2_NOTICE_QA
        // This provider exists only in an explicitly compiled local QA DLL.
        var fixture = Path.Combine(Paths.ConfigPath, "BD2PTBR", "update-notice-qa-feed.json");
        if (!File.Exists(fixture) || new FileInfo(fixture).Length > 1024 * 1024) return null;
        text = File.ReadAllText(fixture);
#else
        var request = (HttpWebRequest)WebRequest.Create(FeedUrl);
        request.AllowAutoRedirect = false;
        request.Timeout = 8000;
        request.ReadWriteTimeout = 8000;
        request.UserAgent = "BD2PTBR-Notice/" + Plugin.PluginVersion;
        using (var response = (HttpWebResponse)request.GetResponse())
        using (var source = response.GetResponseStream())
        using (var buffer = new MemoryStream()) {
            if (response.StatusCode != HttpStatusCode.OK || response.ContentLength > 1024 * 1024 || source == null) return null;
            var chunk = new byte[8192];
            int count;
            while ((count = source.Read(chunk, 0, chunk.Length)) > 0) {
                if (buffer.Length + count > 1024 * 1024) return null;
                buffer.Write(chunk, 0, count);
            }
            text = new UTF8Encoding(false, true).GetString(buffer.ToArray());
        }
#endif
        var feed = JObject.Parse(text);
        var releases = feed["releases"] as JArray;
        if (feed["schemaVersion"]?.Value<int>() != 1 || releases == null || releases.Count > 200) return null;
        string newest = null;
        foreach (var release in releases) {
            var version = release["modVersion"]?.Value<string>();
            var minimum = release["minimumLauncherVersion"]?.Value<string>();
            Version parsed, parsedMinimum;
            Uri asset;
            if (!Version.TryParse(version, out parsed) || !Version.TryParse(minimum, out parsedMinimum) ||
                release["integrationProfile"]?.Value<string>() != Profile ||
                !Uri.TryCreate(release["url"]?.Value<string>(), UriKind.Absolute, out asset) ||
                asset.Scheme != "https" || asset.Host != "github.com" || !asset.IsDefaultPort ||
                !string.IsNullOrEmpty(asset.UserInfo) || !string.IsNullOrEmpty(asset.Fragment) ||
                !asset.AbsolutePath.StartsWith("/kacksdev/browndust2-ptbr/releases/download/", StringComparison.Ordinal)) continue;
            if (newest == null || parsed > Version.Parse(newest)) newest = version;
        }
        return newest;
    }
}

internal sealed class TitleNoticeGate : MonoBehaviour
{
    private TextMeshProUGUI _title;
    private bool _waiting;
    private bool _opening;
    private bool _cancelOpen;
    private string _pendingVersion;
    private GameObject _panel;
    private CanvasGroup _group;
    private RectTransform _card;
    private TextMeshProUGUI _message;
    private TMP_FontAsset _noticeFont;
    private static Sprite _rounded;
    private static Sprite _noticeIcon;
    private Coroutine _reveal;

    internal void Bind(TextMeshProUGUI title) { _title = title; Begin(); }
    private void OnEnable() { Begin(); }
    private void Begin()
    {
        if (_waiting || _panel != null || _title == null || !TitleUpdateNotice.Enabled || !isActiveAndEnabled) return;
        _waiting = true;
        StartCoroutine(AwaitOffer());
    }
    private IEnumerator AwaitOffer()
    {
        var query = TitleUpdateNotice.Query();
        while (!query.IsCompleted) yield return null;
        _waiting = false;
        if (!TitleUpdateNotice.Enabled || _title == null || !_title.isActiveAndEnabled ||
            !_title.gameObject.activeInHierarchy || EventSystem.current == null || query.IsFaulted || query.IsCanceled) yield break;
        var version = query.Result;
        if (version == null) yield break;
        if (!Application.isFocused) { _pendingVersion = version; yield break; }
        TryShow(version);
    }
    private void OnApplicationFocus(bool focused)
    {
        if (!focused || _pendingVersion == null || !TitleUpdateNotice.Enabled || _title == null ||
            !_title.isActiveAndEnabled || !_title.gameObject.activeInHierarchy) return;
        var version = _pendingVersion; _pendingVersion = null;
        TryShow(version);
    }
    private void TryShow(string version)
    {
        try { Show(version); }
        catch (Exception error) { TitleUpdateNotice.Trace("interface indisponível (" + error.GetType().Name + ")."); Hide(); }
    }
    private void Show(string version)
    {
        _noticeFont = null;
        foreach (var font in Resources.FindObjectsOfTypeAll<TMP_FontAsset>()) {
            if (font != null && font.name.IndexOf("notosanscjkkr-medium", StringComparison.OrdinalIgnoreCase) >= 0) {
                _noticeFont = font; break;
            }
        }
        if (_noticeFont == null) _noticeFont = TMP_Settings.defaultFontAsset;
        if (_noticeFont == null || _noticeFont == _title.font) throw new InvalidOperationException("Fonte de interface indisponível.");
        if (!TitleUpdateNotice.ClaimPresentation(version)) return;
        _panel = new GameObject("BD2PTBR.UpdateNotice", typeof(RectTransform), typeof(Canvas), typeof(CanvasScaler), typeof(GraphicRaycaster));
        var canvas = _panel.GetComponent<Canvas>();
        canvas.renderMode = RenderMode.ScreenSpaceOverlay;
        canvas.sortingOrder = 32760;
        var scaler = _panel.GetComponent<CanvasScaler>();
        scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        scaler.referenceResolution = new Vector2(1920, 1080);
        scaler.matchWidthOrHeight = .5f;
        var card = Node("Atualização da tradução", _panel.transform, new Vector2(412, 92));
        _card = (RectTransform)card.transform;
        _card.anchorMin = _card.anchorMax = _card.pivot = Vector2.one;
        _card.anchoredPosition = new Vector2(-24, -24);
        _group = card.AddComponent<CanvasGroup>();
        _group.alpha = 0; _group.blocksRaycasts = true;
        var border = Rounded(card, new Color(.24f, .28f, .34f, .50f));
        border.raycastTarget = false;
        var surface = Node("Fundo", card.transform, new Vector2(410, 90));
        var background = Rounded(surface, new Color(.012f, .014f, .018f, .98f));
        var button = card.AddComponent<Button>(); button.targetGraphic = background;
        button.onClick.AddListener(OpenLauncher);
        var iconNode = Node("Aviso", card.transform, new Vector2(24, 30));
        var iconRect = (RectTransform)iconNode.transform;
        iconRect.anchorMin = iconRect.anchorMax = iconRect.pivot = new Vector2(0, .5f);
        iconRect.anchoredPosition = new Vector2(14, 0);
        var icon = iconNode.AddComponent<Image>();
        icon.sprite = NoticeIcon();
        icon.preserveAspect = true; icon.raycastTarget = false;
        icon.color = new Color(.90f, .93f, .97f, 1);
        _message = Text(card.transform, "Atualização da tradução\nFechar jogo e abrir launcher", 22, new Vector2(316, 68));
        var messageRect = _message.rectTransform;
        messageRect.anchorMin = messageRect.anchorMax = messageRect.pivot = new Vector2(0, .5f);
        messageRect.anchoredPosition = new Vector2(48, 0);
        var close = Node("Dispensar", card.transform, new Vector2(48, 48));
        var closeRect = (RectTransform)close.transform;
        closeRect.anchorMin = closeRect.anchorMax = closeRect.pivot = Vector2.one;
        closeRect.anchoredPosition = new Vector2(-4, -4);
        var closeText = Text(close.transform, "×", 24, new Vector2(36, 40));
        closeText.alignment = TextAlignmentOptions.Center;
        closeText.raycastTarget = false;
        var hitArea = close.AddComponent<Image>(); hitArea.color = Color.clear;
        hitArea.raycastTarget = true; hitArea.canvasRenderer.cullTransparentMesh = false;
        var closeButton = close.AddComponent<Button>(); closeButton.targetGraphic = closeText;
        closeButton.transition = Selectable.Transition.None;
        closeText.color = new Color(.90f, .93f, .97f, 1);
        closeButton.onClick.AddListener(Dismiss);
        _reveal = StartCoroutine(Reveal());
        TitleUpdateNotice.Trace("exibido na tela de título, versão " + version + ".");
    }
    private static Sprite NoticeIcon()
    {
        if (_noticeIcon == null) {
            // The game's notice motif is an exclamation inside a diamond.
            // Draw a tiny, static equivalent instead of loading an atlas or
            // guessing sprite names that may change with a client update.
            const int width = 32, height = 40;
            var pixels = new Color32[width * height];
            for (var y = 0; y < height; y++) for (var x = 0; x < width; x++) {
                var px = x + .5f - width / 2f; var py = y + .5f - height / 2f;
                var edge = Mathf.Abs(Mathf.Abs(px) / 14f + Mathf.Abs(py) / 18f - 1) * 11.05f;
                var outline = Mathf.Clamp01(1.35f - edge);
                var stem = Mathf.Clamp01(1.55f - Mathf.Abs(px)) * Mathf.Clamp01(5.5f - Mathf.Abs(py - 2.5f));
                var dot = Mathf.Clamp01(2.1f - Mathf.Sqrt(px * px + (py + 6.5f) * (py + 6.5f)));
                pixels[y * width + x] = new Color32(255, 255, 255, (byte)(255 * Mathf.Max(outline, Mathf.Max(stem, dot))));
            }
            var texture = new Texture2D(width, height, TextureFormat.RGBA32, false) {
                name = "BD2PTBR.NoticeIcon", hideFlags = HideFlags.HideAndDontSave
            };
            texture.SetPixels32(pixels); texture.Apply(false, true);
            _noticeIcon = Sprite.Create(texture, new Rect(0, 0, width, height), new Vector2(.5f, .5f));
            _noticeIcon.hideFlags = HideFlags.HideAndDontSave;
        }
        return _noticeIcon;
    }
    private static Image Rounded(GameObject node, Color color)
    {
        if (_rounded == null) {
            const int size = 32; const float radius = 8;
            var pixels = new Color32[size * size];
            for (var y = 0; y < size; y++) for (var x = 0; x < size; x++) {
                var dx = Mathf.Max(Mathf.Abs(x + .5f - size / 2f) - (size / 2f - radius), 0);
                var dy = Mathf.Max(Mathf.Abs(y + .5f - size / 2f) - (size / 2f - radius), 0);
                var alpha = Mathf.Clamp01(radius + .5f - Mathf.Sqrt(dx * dx + dy * dy));
                pixels[y * size + x] = new Color32(255, 255, 255, (byte)(255 * alpha));
            }
            var texture = new Texture2D(size, size, TextureFormat.RGBA32, false) { name = "BD2PTBR.NoticeCorners", hideFlags = HideFlags.HideAndDontSave };
            texture.SetPixels32(pixels); texture.Apply(false, true);
            _rounded = Sprite.Create(texture, new Rect(0, 0, size, size), new Vector2(.5f, .5f), 100, 0,
                SpriteMeshType.FullRect, new Vector4(radius, radius, radius, radius));
            _rounded.hideFlags = HideFlags.HideAndDontSave;
        }
        var image = node.AddComponent<Image>(); image.sprite = _rounded; image.type = Image.Type.Sliced; image.color = color;
        return image;
    }
    private IEnumerator Reveal()
    {
        var elapsed = 0f;
        var target = new Vector2(-24, -24);
        // Let the new canvas render at alpha zero before measuring frame time.
        // Startup may otherwise contribute a single multi-second first delta.
        _card.anchoredPosition = target + new Vector2(0, 12);
        yield return null;
        while (_group != null && elapsed < .38f) {
            var t = Mathf.Clamp01(elapsed / .38f); var smooth = t * t * (3 - 2 * t);
            _group.alpha = smooth;
            _card.anchoredPosition = target + new Vector2(0, 12 * (1 - smooth));
            yield return null;
            elapsed += Mathf.Min(Time.unscaledDeltaTime, .05f);
        }
        if (_group != null) { _group.alpha = 1; _group.blocksRaycasts = true; _card.anchoredPosition = target; }
        _reveal = null;
#if BD2_NOTICE_QA
        if (_message != null) {
            _message.ForceMeshUpdate();
            TitleUpdateNotice.Trace("entrada suave concluída; texto cortado=" + _message.isTextTruncated +
                "; margem=" + _message.margin + "; retângulo=" + _message.rectTransform.rect.size + ".");
        }
#endif
        // No animation or Update callback remains after this short entrance.
    }
    private void Dismiss() {
        _cancelOpen = true;
        if (_reveal != null) { StopCoroutine(_reveal); _reveal = null; }
        StartCoroutine(DismissAnimated());
    }
    private IEnumerator DismissAnimated()
    {
        if (_group == null) yield break;
        _group.blocksRaycasts = false;
        var startAlpha = _group.alpha;
        var elapsed = 0f;
        while (_group != null && elapsed < .12f) {
            elapsed += Time.unscaledDeltaTime;
            _group.alpha = startAlpha * (1 - Mathf.Clamp01(elapsed / .12f));
            yield return null;
        }
        Hide();
    }
    private static GameObject Node(string name, Transform parent, Vector2 size)
    {
        var node = new GameObject(name, typeof(RectTransform));
        node.transform.SetParent(parent, false);
        var rect = (RectTransform)node.transform;
        rect.anchorMin = rect.anchorMax = rect.pivot = new Vector2(.5f, .5f);
        rect.sizeDelta = size; rect.anchoredPosition = Vector2.zero;
        return node;
    }
    private TextMeshProUGUI Text(Transform parent, string value, float size, Vector2 bounds)
    {
        var node = Node("Texto", parent, bounds);
        var text = node.AddComponent<TextMeshProUGUI>();
        text.autoSizeTextContainer = false;
        text.rectTransform.sizeDelta = bounds;
        text.font = _noticeFont; text.fontSize = size;
        text.enableAutoSizing = false; text.margin = Vector4.zero;
        text.characterSpacing = 0; text.wordSpacing = 0;
        text.lineSpacing = 0; text.paragraphSpacing = 0;
        text.enableWordWrapping = false; text.overflowMode = TextOverflowModes.Ellipsis;
        text.color = Color.white; text.alignment = TextAlignmentOptions.MidlineLeft;
        text.raycastTarget = false; text.text = value;
        PortugueseFontFallback.EnsureFor(text);
        return text;
    }
    private void OpenLauncher() { if (!_opening) StartCoroutine(OpenAndQuit()); }
    private IEnumerator OpenAndQuit()
    {
        _opening = true;
        _cancelOpen = false;
        if (_message != null) _message.text = "Abrindo o launcher…\nAguarde um momento.";
        var opened = Task.Run(() => {
            try {
                // Read only this launcher's owned registration; URI arguments
                // are never executed. A broken link must not close the game.
                var info = BD2PTBR.Installer.LauncherProtocol.RegisteredStartInfo();
                using (var process = Process.Start(info)) {
                    if (process == null || !process.WaitForInputIdle(10000) || process.HasExited) return false;
                }
                return true;
            } catch (Exception error) { TitleUpdateNotice.Trace("launcher indisponível (" + error.GetType().Name + ")."); return false; }
        });
        while (!opened.IsCompleted) yield return null;
        if (_cancelOpen || _panel == null) yield break;
        if (opened.IsFaulted || opened.IsCanceled || !opened.Result) {
            _opening = false;
            if (_message != null) _message.text = "Launcher indisponível.\nAbra-o manualmente.";
            yield break;
        }
        TitleUpdateNotice.Trace("launcher aberto; encerramento normal do jogo solicitado pelo jogador.");
        Hide();
        Application.Quit();
    }
    private void OnDisable()
    {
        StopAllCoroutines(); _waiting = false; _opening = false; _pendingVersion = null;
        if (_panel != null) TitleUpdateNotice.Trace("ocultado ao desativar a tela de título.");
        Hide();
    }
    private void OnDestroy() { Hide(); }
    private void Hide()
    {
        if (_panel != null) Destroy(_panel);
        _panel = null; _group = null; _message = null;
    }
}
