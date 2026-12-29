using System;
using System.Reflection;
using BepInEx.Logging;
using HarmonyLib;
using TMPro;

namespace BD2PTBR;

// Serialized prefab text can appear after the bounded startup sweeps without
// calling a setter. Translate this one literal on activation, not every frame.
internal static class TouchStartActivationPatcher
{
	private const string Original = "TOUCH TO START";
	private static string _translated;
	private static ManualLogSource _logger;
	private static bool _loggedMatch;
	private static bool _loggedFailure;
	[ThreadStatic] private static bool _applying;

	public static int Install(Harmony harmony, TranslationCatalog catalog, ManualLogSource logger)
	{
		_logger = logger;
		_translated = null;
		_loggedMatch = false;
		_loggedFailure = false;
		if (catalog == null || !catalog.TryTranslateBySource(Original, out string translated) ||
			string.IsNullOrWhiteSpace(translated) || string.Equals(Original, translated, StringComparison.Ordinal))
		{
			logger?.LogWarning("TOUCH TO START: tradução única indisponível; ocorrência não alterada.");
			return 0;
		}
		MethodInfo target = typeof(TextMeshProUGUI).GetMethod("OnEnable",
			BindingFlags.DeclaredOnly | BindingFlags.Instance | BindingFlags.Public | BindingFlags.NonPublic,
			null, Type.EmptyTypes, null);
		if (target == null || target.ReturnType != typeof(void) || target.IsAbstract || target.GetMethodBody() == null)
		{
			logger?.LogWarning("TOUCH TO START: ativação TMP indisponível; ocorrência não alterada.");
			return 0;
		}
		MethodInfo handler = typeof(TouchStartActivationPatcher).GetMethod(nameof(Postfix), BindingFlags.NonPublic | BindingFlags.Static);
		try
		{
			_translated = translated;
			harmony.Patch(target, postfix: new HarmonyMethod(handler));
			return 1;
		}
		catch (Exception ex)
		{
			// This optional title label must not disable the rest of localization.
			_translated = null;
			logger?.LogWarning("TOUCH TO START: não foi possível observar a ativação TMP: " + ex.Message);
			return 0;
		}
	}

	private static void Postfix(object __instance)
	{
		if (_translated == null || _applying || TranslationExecutionGuard.IsVisualTranslationSuppressed) return;
		TextMeshProUGUI text = __instance as TextMeshProUGUI;
		if (text == null || text.gameObject == null || !text.gameObject.scene.IsValid()) return;
		_applying = true;
		try
		{
			string current = text.text;
			bool original = string.Equals(current, Original, StringComparison.Ordinal);
			if (!original && !string.Equals(current, _translated, StringComparison.Ordinal)) return;
			if (original) text.text = _translated;
			PortugueseFontFallback.EnsureFor(text);
			TitleUpdateNotice.Observe(text);
			if (original && !_loggedMatch)
			{
				_loggedMatch = true;
				_logger?.LogInfo("TOUCH TO START traduzido na ativação TMP.");
			}
		}
		catch (Exception ex)
		{
			if (!_loggedFailure)
			{
				_loggedFailure = true;
				_logger?.LogWarning("Falha pontual ao traduzir TOUCH TO START: " + ex.Message);
			}
		}
		finally
		{
			_applying = false;
		}
	}
}
