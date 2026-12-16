using BD2PTBR;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;

// CI checks source contents and refusal without qualification. It does not
// assert possession of game files or approve these pairs for deployment.
if (args.Length != 1) throw new ArgumentException("Expected catalog directory.");
var directory = Path.GetFullPath(args[0]);
var manifest = JObject.Parse(File.ReadAllText(Path.Combine(directory, "manifest.json")));
var seen = new HashSet<string>(StringComparer.Ordinal);
int exact = 0, unqualified = 0, mutations = 0, originals = 0, originalMutations = 0;
void Require(bool condition, string reason)
{
    if (!condition) throw new InvalidDataException(reason);
}
foreach (string file in Directory.GetFiles(directory, "*.jsonl").OrderBy(p => p, StringComparer.Ordinal))
foreach (string line in File.ReadLines(file))
{
    if (string.IsNullOrWhiteSpace(line)) continue;
    var record = JsonConvert.DeserializeObject<TranslationRecord>(line);
    Require(record != null && seen.Add(record.Key), "Invalid or duplicate record.");
    // true is used exclusively to compare the registered source/target contents.
    // The second assertion below verifies the real gate still refuses them.
    Require(CatalogEntryValidation.TryValidate(record, () => true,
        out bool bound, out bool original, out string reason), record.Key + ": " + reason);
    if (bound)
    {
        exact++;
        Require(!CatalogEntryValidation.TryValidate(record, () => false, out _, out _, out _),
            record.Key + ": accepted without physical build proof.");
        unqualified++;
        foreach (string field in new[] { "source", "translation" })
        {
            var changed = JObject.FromObject(record);
            changed[field] = (string)changed[field] + "!";
            Require(!CatalogEntryValidation.TryValidate(changed.ToObject<TranslationRecord>(), () => true,
                out _, out _, out _), record.Key + ": bound-content drift accepted.");
            mutations++;
        }
    }
    else
        Require(CatalogEntryValidation.TryValidate(record, () => false, out _, out _, out _),
            record.Key + ": ordinary validation requires a false qualification.");
    if (original)
    {
        originals++;
        foreach (string field in new[] { "key", "scope", "table", "id", "source", "sourceHash", "translation", "status", "applicationMode" })
        {
            var changed = JObject.FromObject(record);
            changed[field] = field == "id" ? (JToken)60085001 : "invalid";
            Require(!CatalogEntryValidation.TryValidate(changed.ToObject<TranslationRecord>(), () => true,
                out _, out _, out _), "Original-retention drift accepted: " + field);
            originalMutations++;
        }
    }
}
Require(seen.Count == (int)manifest["expectedEffectiveEntries"], "Wrong catalog count.");
Require(exact == (int)manifest["registeredExactCorrections"], "Wrong bound-correction count.");
Require(originals == (int)manifest["retainedOriginalPending"], "Wrong original-retention count.");
Console.WriteLine(JsonConvert.SerializeObject(new {
    schemaVersion = 1, effectiveRecords = seen.Count,
    exactPairContentsValidated = exact, unqualifiedExactPairsRefused = unqualified,
    boundPairMutationsRefused = mutations, retainedOriginalPending = originals,
    originalOperationMutationsRefused = originalMutations,
    physicalBuildVerified = false, runtimeDeploymentApproved = false, sourceStructureReady = true
}, Formatting.Indented));
