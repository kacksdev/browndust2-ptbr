using System;

namespace BD2PTBR;

internal static class CatalogEntryValidation
{
    internal const string OriginalPendingMode = "keep_original_pending";

    internal static bool HasPayload(TranslationRecord record)
    {
        return record != null && (!string.IsNullOrEmpty(record.ApplicationMode) ||
            (record.Translation != null &&
             (!string.IsNullOrWhiteSpace(record.Translation) || string.IsNullOrWhiteSpace(record.Source))));
    }

    internal static bool TryValidate(TranslationRecord record, Func<bool> confirmBuild,
        out bool exactPair, out bool originalPending, out string reason)
    {
        exactPair = false;
        originalPending = false;
        if (record == null || string.IsNullOrWhiteSpace(record.Key))
        {
            reason = "Missing catalog key";
            return false;
        }
        if (!string.IsNullOrEmpty(record.ApplicationMode))
        {
            originalPending = record.ApplicationMode == OriginalPendingMode
                && record.Key == "pack11012|QuestTextTable|60085000"
                && record.Source == "Strange Request(EN)"
                && record.SourceHash == "78d8f17aeb228ac19d808f2d23b17020b08df35b7e39ccdfd536b258aecf9bac"
                && record.Translation == null && record.Status == "original_pending"
                && record.Scope == "pack11012" && record.Table == "QuestTextTable" && record.Id == 60085000;
            reason = originalPending ? null : "Unknown or changed original-retention operation";
            return originalPending;
        }
        if (!HasPayload(record))
        {
            reason = "Missing translation without an approved original operation";
            return false;
        }
        return PlaceholderValidator.HasExactPairTokens(record.Key, record.Source, record.Translation,
            confirmBuild, out exactPair, out reason);
    }
}
