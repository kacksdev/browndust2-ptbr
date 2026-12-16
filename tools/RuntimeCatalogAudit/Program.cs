using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using BD2PTBR;
using Newtonsoft.Json;

namespace BD2PTBR.RuntimeCatalogAudit;

internal static class Program
{
	private const int ExpectedEffectiveRecords = 223731;

	private static int Main(string[] args)
	{
		if (args.Length > 4 || args.Length == 3)
		{
			Console.Error.WriteLine("Uso: auditor [catálogo] [quantidade] [pasta de dados do jogo] [pasta persistente]");
			return 2;
		}
		int expectedEffectiveRecords = ExpectedEffectiveRecords;
		if (args.Length > 1 && (!int.TryParse(args[1], out expectedEffectiveRecords) || expectedEffectiveRecords <= 0))
		{
			Console.Error.WriteLine("Quantidade efetiva esperada inválida: " + args[1]);
			return 2;
		}
		string catalogDirectory = args.Length > 0
			? Path.GetFullPath(args[0])
			: Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "..", "work", "release-catalog-v090"));
		if (!Directory.Exists(catalogDirectory))
		{
			Console.Error.WriteLine("Catálogo não encontrado: " + catalogDirectory);
			return 2;
		}

		HashSet<string> seen = new HashSet<string>(StringComparer.Ordinal);
		List<object> failures = new List<object>();
		int invalidCount = 0;
		int exactPairsValidated = 0;
		int retainedOriginalPending = 0;
		var verifiedBuild = new Lazy<bool>(() => args.Length == 4 &&
			PlaceholderValidator.VerifyExactBuild(Path.GetFullPath(args[2]), Path.GetFullPath(args[3])));
		string[] files = Directory.GetFiles(catalogDirectory, "*.jsonl", SearchOption.AllDirectories);
		Array.Sort(files, StringComparer.OrdinalIgnoreCase);
		Array.Reverse(files);
		foreach (string file in files)
		{
			int lineNumber = 0;
			foreach (string line in File.ReadLines(file))
			{
				lineNumber++;
				if (string.IsNullOrWhiteSpace(line))
				{
					continue;
				}
				TranslationRecord record = JsonConvert.DeserializeObject<TranslationRecord>(line);
				if (record == null || string.IsNullOrWhiteSpace(record.Key) || !CatalogEntryValidation.HasPayload(record) || !seen.Add(record.Key))
				{
					continue;
				}
				if (!CatalogEntryValidation.TryValidate(record, () => verifiedBuild.Value,
					out bool exactPair, out bool originalPending, out string reason))
				{
					invalidCount++;
					if (failures.Count < 20)
					{
						failures.Add(new
						{
							file = Path.GetFileName(file),
							line = lineNumber,
							key = record.Key,
							reason
						});
					}
				}
				else if (exactPair)
				{
					exactPairsValidated++;
				}
				else if (originalPending)
				{
					retainedOriginalPending++;
				}
			}
		}

		var result = new
		{
			expectedEffectiveRecords,
			effectiveRecords = seen.Count,
			runtimeMarkerFailures = invalidCount,
			exactPairsValidated,
			retainedOriginalPending,
			validatedTranslationEntries = seen.Count - invalidCount - retainedOriginalPending,
			qualifiedBuild = verifiedBuild.IsValueCreated ? (bool?)verifiedBuild.Value : null,
			ready = seen.Count == expectedEffectiveRecords && invalidCount == 0,
			failures
		};
		Console.WriteLine(JsonConvert.SerializeObject(result, Formatting.Indented));
		return result.ready ? 0 : 1;
	}
}
