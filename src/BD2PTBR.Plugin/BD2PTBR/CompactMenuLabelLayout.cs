using System;
using System.Runtime.CompilerServices;
using TMPro;

namespace BD2PTBR;

// The lobby uses a two-line slot for Daily Collection. Its translated label
// must be allowed to wrap, while the wider page title keeps its own layout.
internal static class CompactMenuLabelLayout
{
	private const string Label = "Coleta diária";
	private const string WrappedLabel = "Coleta\ndiária";

	private sealed class PreviousLayout
	{
		public bool WordWrapping;
	}

	private static readonly ConditionalWeakTable<TMP_Text, PreviousLayout> Changed = new();

	internal static void EnsureFor(TMP_Text text)
	{
		if (text == null)
		{
			return;
		}
		var rectTransform = text.rectTransform;
		bool plainLabel = string.Equals(text.text, Label, StringComparison.Ordinal);
		bool wrappedLabel = string.Equals(text.text, WrappedLabel, StringComparison.Ordinal);
		bool compact = false;
		if (rectTransform != null && (plainLabel || wrappedLabel))
		{
			var rect = rectTransform.rect;
			// Limit the change to a small slot that already has room for two lines.
			compact = text.fontSize > 0f && rect.width >= text.fontSize * 3f &&
				rect.width <= text.fontSize * 8f && rect.height >= text.fontSize * 1.8f &&
				rect.height <= text.fontSize * 4f;
		}
		if (!compact)
		{
			if (Changed.TryGetValue(text, out var previous))
			{
				text.enableWordWrapping = previous.WordWrapping;
				Changed.Remove(text);
				if (wrappedLabel)
				{
					text.text = Label;
				}
			}
			return;
		}
		if (!Changed.TryGetValue(text, out _))
		{
			Changed.Add(text, new PreviousLayout { WordWrapping = text.enableWordWrapping });
		}
		text.enableWordWrapping = true;
		// The native 120-unit box extends beyond the neighbouring button's slot.
		// Keep its geometry; a presentation-only break preserves the full label.
		if (plainLabel)
		{
			text.text = WrappedLabel;
		}
	}
}
