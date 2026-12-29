using System;

namespace BD2PTBR;

internal static class UpdateNoticePolicy
{
    internal static bool ShouldShow(string installed, string offered, string lastPresented)
    {
        Version current, next, previous;
        if (!Version.TryParse(installed, out current) || !Version.TryParse(offered, out next) || next <= current) return false;
        return string.IsNullOrEmpty(lastPresented) || (Version.TryParse(lastPresented, out previous) && next > previous);
    }
}
