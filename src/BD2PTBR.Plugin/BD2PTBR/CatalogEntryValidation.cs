using System;
using System.Collections.Generic;
using System.Globalization;
using System.Security.Cryptography;
using System.Text;

namespace BD2PTBR;

internal static class CatalogEntryValidation
{
    internal const string OriginalPendingMode = "keep_original_pending";

    private static readonly Dictionary<string, string> OriginalSourceHashes = new Dictionary<string, string>(StringComparer.Ordinal)
    {
        ["pack11012|QuestTextTable|60085000"] = "78d8f17aeb228ac19d808f2d23b17020b08df35b7e39ccdfd536b258aecf9bac",
        ["common|NameTextTable|51009112"] = "522895b7ec3985ef4dbd8179ed34b2a93df5a3cc1e1793f4f0cce2094097b8c0",
        ["common|NameTextTable|51009122"] = "522895b7ec3985ef4dbd8179ed34b2a93df5a3cc1e1793f4f0cce2094097b8c0",
        ["common|NameTextTable|51009132"] = "522895b7ec3985ef4dbd8179ed34b2a93df5a3cc1e1793f4f0cce2094097b8c0",
        ["common|NameTextTable|51009142"] = "522895b7ec3985ef4dbd8179ed34b2a93df5a3cc1e1793f4f0cce2094097b8c0",
        ["common|NameTextTable|51009152"] = "522895b7ec3985ef4dbd8179ed34b2a93df5a3cc1e1793f4f0cce2094097b8c0",
        ["common|NameTextTable|51009162"] = "522895b7ec3985ef4dbd8179ed34b2a93df5a3cc1e1793f4f0cce2094097b8c0",
        ["common|ProfileTextTable|4001092"] = "965b76713cba68174b97c771a374efcd82942e06306b788dd09e0d1fcf5d1d31"
    };

    private static bool IsOriginalRetention(TranslationRecord record)
    {
        if (record.ApplicationMode != OriginalPendingMode || record.Translation != null || record.Status != "original_pending"
            || record.Source == null || !OriginalSourceHashes.TryGetValue(record.Key, out string expected)
            || record.SourceHash != expected) return false;
        string[] identity = record.Key.Split('|');
        if (record.Scope != identity[0] || record.Table != identity[1]
            || record.Id.ToString(CultureInfo.InvariantCulture) != identity[2]) return false;
        using (var hash = SHA256.Create())
            return BitConverter.ToString(hash.ComputeHash(Encoding.UTF8.GetBytes(record.Source))).Replace("-", "").ToLowerInvariant() == expected;
    }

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
            originalPending = IsOriginalRetention(record);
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
