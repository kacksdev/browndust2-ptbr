using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.RegularExpressions;

namespace BD2PTBR;

internal static class PlaceholderValidator
{
	private const string FormattingTokenException = "common|LocalTextTable|1081";

	private const string StoryTooltipGodsLabel = "common|StoryTooltipTextTable|2";

	private const string WorldBookKeyPrefix = "common|WorldbookTextTable|";

	private static readonly Regex TokenPattern = new Regex(@"<\s*/?[A-Za-z][^>]*>|<#[0-9A-Fa-f]{6,8}>|<\d+<|>\d+>|\{\d+\{|\}\d+\}|\[\d+\[|\]\d+\]|&\d+&|\{[^{}\r\n]+\}|%[A-Za-z][A-Za-z0-9_]*%|%\d*\$?[A-Za-z]|\\[nrt]|\[[0-9][0-9.,%+\- ]*\]|#[0-9A-Fa-f]{6,8}", RegexOptions.Compiled | RegexOptions.CultureInvariant);

	public static bool HasSameTokens(string key, string source, string translation, out string reason)
	{
		List<string> list = Extract(source);
		List<string> list2 = Extract(translation);
		if (string.Equals(key, FormattingTokenException, StringComparison.Ordinal))
		{
			list.RemoveAll(IsLayoutToken);
			list2.RemoveAll(IsLayoutToken);
		}
		if (string.Equals(key, StoryTooltipGodsLabel, StringComparison.Ordinal))
		{
			list.RemoveAll(token => string.Equals(token, "%Gods%", StringComparison.Ordinal));
		}
		if (!string.IsNullOrEmpty(key) && key.StartsWith(WorldBookKeyPrefix, StringComparison.Ordinal))
		{
			list.RemoveAll(token => string.Equals(token, "%Gods%", StringComparison.Ordinal));
		}
		if (list.SequenceEqual(list2, StringComparer.Ordinal))
		{
			reason = null;
			return true;
		}
		reason = "tokens do original: [" + string.Join(", ", list) + "]; tokens da tradução: [" + string.Join(", ", list2) + "]";
		return false;
	}


    // Verified on the recorded 2.40.16 build only (AI_HANDOFF.md / lots 2125 and 2284).
    private const string AccelerationTextEquivalent = "For <#ffa024>{5{ turn(s)</color>, accelerate (Acceleration), applying <#ffa024>}13}</color> stacks of an effect that increases your <#ffa024>ATK</color> by <#ffa024>}6}%</color> for <#ffa024>}5} turn(s)</color> whenever you stack a Chain with an attack. Can stack up to <#ffa024>}15}</color> times. If you have <#ffa024>24</color> or more <#ffa024>ATK Boost</color> stacks, apply a <#ffa024>=6=%</color> <#ffa024>Chain DMG Increase (Dealt)</color> to yourself for <#ffa024>=5= turn(s)</color>. Attack the enemy <#ffa024>8 times</color>, dealing <#ddc37a><1<</color> <#ddc37a>Physical DMG</color> equal to <#ffa024><6<%</color> of your <#ffa024>ATK</color> per hit.";
    private const string AccelerationNodeAddTextEquivalent = "For <#ffa024>{5{ turn(s)</color>, accelerate (Acceleration), applying <#ffa024>}13}</color> stacks of an effect that increases your <#ffa024>ATK</color> by <#ffa024>}6}%</color> for <#ffa024>}5} turn(s)</color> whenever you stack a Chain with an attack. Can stack up to <#ffa024>}15}</color> times. |If you have <#ffa024>24</color> or more <#ffa024>ATK Boost</color> stacks, apply a <#ffa024>=6=%</color> <#ffa024>Chain DMG Increase (Dealt)</color> to yourself for <#ffa024>=5= turn(s)</color>. |Attack the enemy <#ffa024>8 times</color>, dealing <#ddc37a><1<</color> <#ddc37a>Physical DMG</color> equal to <#ffa024><6<%</color> of your <#ffa024>ATK</color> per hit.";

    private static readonly Dictionary<string, string[]> ExactPairs = new Dictionary<string, string[]>(StringComparer.Ordinal)
    {
        ["common|SkillTextTable.NodeAddText|20675040"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.NodeAddText|20675041"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.NodeAddText|20675042"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.NodeAddText|20675043"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.NodeAddText|20675044"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.NodeAddText|20675045"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.NodeAddText|21675020"] = new [] { "c53bc7c148133cb8434726211bceeacf2b36be5a2d92b357cdd795eaad9d094e", "f9c59450e9e69269eea5cef8572e855c33201e88da6df32a46f8d5495089b388", AccelerationNodeAddTextEquivalent },
        ["common|SkillTextTable.Text|20675040"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
        ["common|SkillTextTable.Text|20675041"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
        ["common|SkillTextTable.Text|20675042"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
        ["common|SkillTextTable.Text|20675043"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
        ["common|SkillTextTable.Text|20675044"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
        ["common|SkillTextTable.Text|20675045"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
        ["common|SkillTextTable.Text|21675020"] = new [] { "eae6de675c699bdbad50f7411472ae030fba7b3d2d52a144adf91c33378a02a2", "a386a87e076a2fe56eb2cc7eae5e06fb72cf8b6ca8c03157d9bdb54bdec37412", AccelerationTextEquivalent },
             ["common|LocalTextTable|125634"] = new [] { "d2ddff2128573aa91e3ce87a70dc20643160870d39caf340769aa428760f5b08", "ff0de619492d5da96569fa6d15c18a9e545c82aa234f8effef474c273f237d46", "{0} summoned <#49A7FF>Lv.{2} {3}</color> with a <#49A7FF>{1}%</color> chance." },
             ["common|LocalTextTable|125659"] = new [] { "f6dbf2b5eeaf9304469a667016b8b4fa55bb7be7336cf991c463f1ec7b966abc", "321dcaaef5e8933af2fbf4f98b8dcf59edd46cf1025a441bf4082d5409e87dd0", "{0} summoned <#B173E5>Lv.{2} {3}</color> with a <#B173E5>{1}%</color> chance." },
             ["common|LocalTextTable|125670"] = new [] { "5db74a43c1a6a82aad70046461d4e6f375d44f9cea21dedd35793f73c75e81c6", "4cbc7c6fb92e4bf90b03da3c964b1a1d26f76c77389fdfd662dbe69a6eed6a38", "{0} summoned <#D13C3C>Lv.{2} {3}</color> with a <#D13C3C>{1}%</color> chance." },
             ["common|LocalTextTable|220005"] = new [] { "d4231b4dfeb8f6a8b0640101b41cc2c0440b483fabccb92543f93c2f0a894391", "bb6f51ac2b87d918c77beb66a5fdffd2e12d1f7a2370b58c5bcca1d185183940", "Production proceeds in batches of 100, and if the connection is terminated, some materials will be returned." },
             ["common|LocalTextTable|10010"] = new [] { "97859b632e0095818659fd78d227b5e36cac508631b483ccb4f73bbed10567fb", "406126f0e20a02c5ec33a86f9691d0d04231c113aa925020958b1b8ec62768bd", "The central weak spot takes in <#ddc37a>100%</color> more damage.\\nThe other weak spots take in <#ddc37a>50%</color> more damage.\\nIt's immune to <#ddc37a>knockback and silence</color>.\\nSkill DMG is reduced on the area where the <#ddc37a>debuff</color> is applied." },
             ["common|LocalTextTable|10016"] = new [] { "7085c09e21f8bb1366928821b6524933a36527f5a2531be82d757a4175477758", "77410e19d572cf537fe6d40a176aea0a33a6e3b536abcebf3ecd0abf793ed103", "The central weak spot takes in <#ddc37a>100%</color> more damage.\\nThe left weak spot takes in <#ddc37a>200%</color> more damage.\\nIt's immune to <#ddc37a>knockback and silence</color>.\\nSkill DMG is reduced on the area where the <#ddc37a>debuff</color> is applied." },
             ["common|LocalTextTable|10019"] = new [] { "b44a0c490552fc0ff7509264f40cef3904f9317a6a69cc4321e10a1a5b793bf3", "a4ccfd4220d2452d891d0e3e4af37f5a81f98a64deb63a230c62a0b9af69574a", "The head takes in <#ddc37a>400%</color> more damage.\\nThe other weak spots take in <#ddc37a>100%</color> more damage.\\nIt's immune to <#ddc37a>knockback and silence</color>.\\nSkill DMG is reduced on the area where the <#ddc37a>debuff</color> is applied." },
             ["common|LocalTextTable|10091"] = new [] { "36f611e7956a483a569a24d2a87f1af9273e96ec7c04c402418c8032d3312aa9", "4c8b0fdaac6cf6d949df2c7fc5085a2b9059afe93edebb36c2f11d458a544740", "When the hunt begins, it starts with <#ddc37a>15 SP</color>.\\nRecovers <#ddc37a>6 SP</color> every turn thereafter.\\nIf <#ddc37a>3+ Chains</color> are stacked on a fiend's Weak Part, all parts take definitive Crit DMG until the end of the fiend's turn." },
             ["common|RandomBoxTextTable|33622"] = new [] { "71bb50e8e1769e7b2889869c72f288abcb8b3f10c6e540fedc6138bba5f886f7", "bc5e1d6422abf54f871d949cc7567e76472136bcdaedbb78895929b5318456d4", "Chest which contains 3 of each Fire, Water, Wind, Light and Dark Blue stones." },
        ["common|LocalTextTable|10069"] = new [] { "07f427b148b4fc82988d41f27402c5a7a02d06e2e29e63e85624d229833906ae", "fab9cbd24df6a3ba77bf01d012de0b34fee2bb4e54b278cb3188910f50f861f7", "When the hunt begins, it starts with <#ddc37a>20 SP</color>. Recovers <#ddc37a>5 SP</color> every turn thereafter. If <#ddc37a>3+ Chains</color> are stacked on a fiend's Weak Part, all parts take definitive Crit DMG until the end of the fiend's turn." },
        ["common|LocalTextTable|140077"] = new [] { "4886d8588ec63a0d5902f5cb0ffcf653fabf2e09191bd80e328efb057d71b53d", "1d74988b307c7edb3a6c43145ea867f1300bc521418a9a857cb6a6ca36e4659f", "By clearing the Basic Pass, you can obtain 9 sets of the School Bathroom set, which consists of 8 pieces of furniture.\\nBy purchasing and clearing the Luxury Pass, you can obtain 9 sets of the School Athletics Room set, which is made up of 19 types of furniture.\\n\\nThe School Athletics Room set includes My Room furniture that only specific characters can interact with.\\nTrack and Field Captain Levia and Track and Field Team Loen can interact with them.\\n\\nThe Track and Field Captain Levia and Track and Field Team Loen costumes are not included in the pass rewards." },
        ["common|NameTextTable|64206"] = new [] { "48125c448f1a8d889501ce6b1fcb7df9a952f2735a8c8ee547983a3bcd569d36", "4c977d4cda632dbc9c7344f471a2da00f4b8ec550a7444a839e65b83ab5aa37a", "Season Info: Season {0}\\nProof that you were the greatest contributor in subjugating E.O.N. (Wind)." },
        ["common|NameTextTable|64210"] = new [] { "89336f74e72b4b8068b9587714910a0cdf270ea079b6b8910adcecef1820ec31", "1711ebde23acbe73a1aa57e7fbbd03a9ff83fb99f3bc88a7a8124b55689e4ba1", "Season Info: Season {0}\\nProof that you were the greatest contributor to the subjugation of the Ashen Salamander." },
        ["common|NameTextTable|64211"] = new [] { "c7cdd2192038a0f88f7edd606a3d9babf3df03c6ff84de2b9fc2b6eb2fffd96a", "078c953fe9c6776a0b407dede8ee56d8a8bc60d759c48c067018001c8f2fe4c8", "Season Info: Season {0}\\nProof of excellent results in subjugating the Ashen Salamander." },
        ["common|NameTextTable|64212"] = new [] { "0c0001de31d2853b75e8ee8cdb2c5c0f3953cf558a377b9e20351a93687cb094", "ccbff97436e34c06ca11b01443707334673ab3cafb4d8509e45b7481a529f981", "Season Info: Season {0}\\nProof of active participation in subjugating the Ashen Salamander." },
        ["common|NameTextTable|64213"] = new [] { "6bc184a83af01df761bc291a1aee4b16fad3bb6d8743fca0057c905dc7dca01d", "f2c145fdc87356887320f3f80ee73378de706233ec49b63bfa17ae49bddcc17b", "Season Info: Season {0}\\nProof of having made significant contributions to subjugating the Ashen Salamander." },
        ["common|NameTextTable|64214"] = new [] { "45fa611c92f632092a6832cea73a9c94c252d0fb524c29412d6caea542e2cf02", "2fd2faa98ba1c7dec1a218236b838f247e9a08bad1a08bf3d361ef448b01145c", "Season Info: Season {0}\\nProof that you were the greatest contributor to the subjugation of Frost Spirit." },
        ["common|NameTextTable|64215"] = new [] { "8ceaaa1010f000189d99cfa9c4c64e54944a7c25baa99e07a3f76ade8c2c98f1", "525b94ce9746efb3ad3a004d35d0909daae0c7198b9ac0059605e23668599e1d", "Season Info: Season {0}\\nProof of excellent results in subjugating Frost Spirit." },
        ["common|NameTextTable|64216"] = new [] { "1d28b3098b65861a0bc1d6a0b2c80a1546fb048bed5bbe1dee87f85af11c7195", "619a0eb1c7ea8d84a9da21a08e6a117c5e8b49933cedc9a7344f4594b1d12d65", "Season Info: Season {0}\\nProof of active participation in subjugating Frost Spirit." },
        ["common|NameTextTable|64217"] = new [] { "7fd4a11a8a69b623081c40e70e9f02da6b71485f99dc0caf02ef18dbf095caa4", "8933e881024ba5a4c624cb59b90411e9bd03ba91d7f36e3d2a6502fb9a928686", "Season Info: Season {0}\\nProof of having made significant contributions to subjugating Frost Spirit." },
        ["common|NameTextTable|600161"] = new [] { "59d7fe89b340b1a501e28edde415641790ce5d5a16384773e66111f5e6791551", "5de9857c821005891cedd73cba492808ec97dfb2043d8f6571be8e5dd52e4542", "Reclaimed Destiny Sacred Justia - Cutscene Effect 3" },
        ["common|NameTextTable|6100008"] = new [] { "90425ee0dba1f48484f1527632328266b9c477c3abb4d1ef7abdb4a45bd11a00", "520111cae8a03bb69b77a73282ca0827dd7775b10c335f61d4335b3d75253dd7", "A shadow that devours souls {0}" },
        ["common|NameTextTable|51009112"] = new [] { "d18d42afffdd621f6967dc9fab76bacec76728b567ccb70e2022aca47702aeaa", "88320aba7df1b064dc30e883589862eb3402ae151ca4bfa5ecb203be6bd7d67c", "<#f0e68c>Every {cooltime}s:</color> For <sprite=13> Characters on a <sprite=19>, increase Action Speed by <#ffd400>{id_1_effectValue}%</color> for <#ffd400>{id_1_effectValue2Per100}</color>s for each Buff they have. For <sprite=15> Characters on a <sprite=21>, increase Action Speed by <#ffd400>{id_2_effectValue}%</color> for <#ffd400>{id_2_effectValue2Per100}</color>s for each Debuff the opponent has." },
        ["common|NameTextTable|51009122"] = new [] { "d18d42afffdd621f6967dc9fab76bacec76728b567ccb70e2022aca47702aeaa", "88320aba7df1b064dc30e883589862eb3402ae151ca4bfa5ecb203be6bd7d67c", "<#f0e68c>Every {cooltime}s:</color> For <sprite=13> Characters on a <sprite=19>, increase Action Speed by <#ffd400>{id_1_effectValue}%</color> for <#ffd400>{id_1_effectValue2Per100}</color>s for each Buff they have. For <sprite=15> Characters on a <sprite=21>, increase Action Speed by <#ffd400>{id_2_effectValue}%</color> for <#ffd400>{id_2_effectValue2Per100}</color>s for each Debuff the opponent has." },
        ["common|NameTextTable|51009132"] = new [] { "d18d42afffdd621f6967dc9fab76bacec76728b567ccb70e2022aca47702aeaa", "88320aba7df1b064dc30e883589862eb3402ae151ca4bfa5ecb203be6bd7d67c", "<#f0e68c>Every {cooltime}s:</color> For <sprite=13> Characters on a <sprite=19>, increase Action Speed by <#ffd400>{id_1_effectValue}%</color> for <#ffd400>{id_1_effectValue2Per100}</color>s for each Buff they have. For <sprite=15> Characters on a <sprite=21>, increase Action Speed by <#ffd400>{id_2_effectValue}%</color> for <#ffd400>{id_2_effectValue2Per100}</color>s for each Debuff the opponent has." },
        ["common|NameTextTable|51009142"] = new [] { "d18d42afffdd621f6967dc9fab76bacec76728b567ccb70e2022aca47702aeaa", "88320aba7df1b064dc30e883589862eb3402ae151ca4bfa5ecb203be6bd7d67c", "<#f0e68c>Every {cooltime}s:</color> For <sprite=13> Characters on a <sprite=19>, increase Action Speed by <#ffd400>{id_1_effectValue}%</color> for <#ffd400>{id_1_effectValue2Per100}</color>s for each Buff they have. For <sprite=15> Characters on a <sprite=21>, increase Action Speed by <#ffd400>{id_2_effectValue}%</color> for <#ffd400>{id_2_effectValue2Per100}</color>s for each Debuff the opponent has." },
        ["common|NameTextTable|51009152"] = new [] { "d18d42afffdd621f6967dc9fab76bacec76728b567ccb70e2022aca47702aeaa", "88320aba7df1b064dc30e883589862eb3402ae151ca4bfa5ecb203be6bd7d67c", "<#f0e68c>Every {cooltime}s:</color> For <sprite=13> Characters on a <sprite=19>, increase Action Speed by <#ffd400>{id_1_effectValue}%</color> for <#ffd400>{id_1_effectValue2Per100}</color>s for each Buff they have. For <sprite=15> Characters on a <sprite=21>, increase Action Speed by <#ffd400>{id_2_effectValue}%</color> for <#ffd400>{id_2_effectValue2Per100}</color>s for each Debuff the opponent has." },
        ["common|NameTextTable|51009162"] = new [] { "d18d42afffdd621f6967dc9fab76bacec76728b567ccb70e2022aca47702aeaa", "88320aba7df1b064dc30e883589862eb3402ae151ca4bfa5ecb203be6bd7d67c", "<#f0e68c>Every {cooltime}s:</color> For <sprite=13> Characters on a <sprite=19>, increase Action Speed by <#ffd400>{id_1_effectValue}%</color> for <#ffd400>{id_1_effectValue2Per100}</color>s for each Buff they have. For <sprite=15> Characters on a <sprite=21>, increase Action Speed by <#ffd400>{id_2_effectValue}%</color> for <#ffd400>{id_2_effectValue2Per100}</color>s for each Debuff the opponent has." },
        ["common|NameTextTable|51013911"] = new [] { "f50c996fec2d5ceb7fa4229abc2ac54ecf57d7511445669eb4a224d03efbf65d", "54ce362591216a673a7cfdc924bead61bfd0423149ff6673af2408c8e800c705", "<#f0e68c>On hit:</color> <#ffd400>{resultRatio}%</color> chance to spend <#ffd400>{id_1_triggerValue2}</color> <sprite=4> and apply <#ffd400>{id_2_effectValue}</color> <sprite=9> to the opponent." },
        ["common|NameTextTable|51013921"] = new [] { "f50c996fec2d5ceb7fa4229abc2ac54ecf57d7511445669eb4a224d03efbf65d", "54ce362591216a673a7cfdc924bead61bfd0423149ff6673af2408c8e800c705", "<#f0e68c>On hit:</color> <#ffd400>{resultRatio}%</color> chance to spend <#ffd400>{id_1_triggerValue2}</color> <sprite=4> and apply <#ffd400>{id_2_effectValue}</color> <sprite=9> to the opponent." },
        ["common|NameTextTable|51013931"] = new [] { "f50c996fec2d5ceb7fa4229abc2ac54ecf57d7511445669eb4a224d03efbf65d", "54ce362591216a673a7cfdc924bead61bfd0423149ff6673af2408c8e800c705", "<#f0e68c>On hit:</color> <#ffd400>{resultRatio}%</color> chance to spend <#ffd400>{id_1_triggerValue2}</color> <sprite=4> and apply <#ffd400>{id_2_effectValue}</color> <sprite=9> to the opponent." },
        ["common|NameTextTable|51013941"] = new [] { "f50c996fec2d5ceb7fa4229abc2ac54ecf57d7511445669eb4a224d03efbf65d", "54ce362591216a673a7cfdc924bead61bfd0423149ff6673af2408c8e800c705", "<#f0e68c>On hit:</color> <#ffd400>{resultRatio}%</color> chance to spend <#ffd400>{id_1_triggerValue2}</color> <sprite=4> and apply <#ffd400>{id_2_effectValue}</color> <sprite=9> to the opponent." },
        ["common|NameTextTable|51013951"] = new [] { "f50c996fec2d5ceb7fa4229abc2ac54ecf57d7511445669eb4a224d03efbf65d", "54ce362591216a673a7cfdc924bead61bfd0423149ff6673af2408c8e800c705", "<#f0e68c>On hit:</color> <#ffd400>{resultRatio}%</color> chance to spend <#ffd400>{id_1_triggerValue2}</color> <sprite=4> and apply <#ffd400>{id_2_effectValue}</color> <sprite=9> to the opponent." },
        ["common|NameTextTable|51013961"] = new [] { "f50c996fec2d5ceb7fa4229abc2ac54ecf57d7511445669eb4a224d03efbf65d", "54ce362591216a673a7cfdc924bead61bfd0423149ff6673af2408c8e800c705", "<#f0e68c>On hit:</color> <#ffd400>{resultRatio}%</color> chance to spend <#ffd400>{id_1_triggerValue2}</color> <sprite=4> and apply <#ffd400>{id_2_effectValue}</color> <sprite=9> to the opponent." },
        ["common|NameTextTable|55000711"] = new [] { "b2fed7e90fa211823fa46f78126f2e4d3a6c26fbbf4467bf0a162556d391ee5d", "d9a7e47caf9efd31a2cfd3a2b81bc542243184f09c96fc34f75e3e454fd47cd8", "<#f0e68c>Every cooldown:</color> Gain <#ffd400>{id_1_effectValue}</color> <sprite=3>." },
        ["common|NameTextTable|55007111"] = new [] { "063fb683600085de48786baced3d19da966fd37ac3cf655be92d2dfd3430526f", "db1afded2be614fc5270c8a0f69ab18b85b64b3d06cbf1e149f1488a60414588", "For every <sprite=8> the opponent has, increase DMG dealt by <#ffd400>{id_1_effectValuePer10}</color>." },
        ["common|ProfileTextTable|4001092"] = new [] { "327b5dea83bf6cfca527ab2baa2d563a4711364cf8fc0f749c5efab06e91392d", "f6e779554258bf15e3a46a45bfc26d61c6397e32d9306c7045ec94b57eb4766b", "June 7th" },
        ["common|QuestTextTable|62026"] = new [] { "1414c431f0d83dce02445f043683a40f9bc24cf56fcc26cbd18682fb9c6ecbf2", "635d8934ed41bad5ca238ce1da8e8c3dc8f461f43e219e2a93ba9b87bbf5435a", "Defeat Lupucan in the Seal Designation Room on the 7th floor of the Magic Tower." },
        ["common|LocalTextTable|10038"] = new [] { "4a0692723e43482c0856851f37060a8b4d98099dbae04499c7a9307dbfde01e2", "464f5b2d5e435136bc33b747b414468b22f20069eb8830b0521a82b65f790a30", "At the start of the battle, it starts with <#ddc37a>20 SP</color>. Recovers <#ddc37a>5 SP</color> every turn thereafter. If <#ddc37a>3+ Chains</color> are stacked on a fiend's Weak Part, all parts take guaranteed Crit DMG until the end of the fiend's turn." },
        ["common|LocalTextTable|10040"] = new [] { "d1e7c53fa8d55d5435d4940edf6c277b73ec6313ebaa7c7f3919db14729d1008", "b6b2476e971939de58732438f44328f2ce2130cb1e55c0b47734ac7be2c5808e", "At the start of the battle, it starts with <#ddc37a>20 SP</color>. Recovers <#ddc37a>5 SP</color> every turn thereafter. If <#ddc37a>3+ Chains</color> are stacked on a fiend's Weak Part, all parts take guaranteed Crit DMG until the end of the fiend's turn.\\nDue to the <#ddc37a>Battle Environment Effect</color> being applied, the efficiency of Property DMG Reinforcement skills for the user group is reduced by 90%." },
        ["common|LocalTextTable|10042"] = new [] { "42594fa3b9a1ced7b2de921c09bd7d9b837056b28d1073fe66f63c37cf0d752c", "464f5b2d5e435136bc33b747b414468b22f20069eb8830b0521a82b65f790a30", "At the start of the battle, it starts with <#ddc37a>20 SP</color>. Recovers <#ddc37a>5 SP</color> every turn thereafter. If <#ddc37a>3+ Chains</color> are stacked on a fiend's Weak Part, all parts take guaranteed Crit DMG until the end of the fiend's turn." },
        ["common|LocalTextTable|10046"] = new [] { "c1caf4ab12d03b11b3ccc362d061833eda0cf9aa10fe76c2049982d38e176d54", "c1f39586bab25f8106d2ba5ec70bb4ae3927fa41d7f3f8de3648634d01d0f49d", "At the start of the battle, it starts with <#ddc37a>20 SP</color>.\\n<#ddc37a>Recovers 5 SP</color> every turn thereafter.\\nIf <#ddc37a>3+ Chains</color> are stacked on a fiend's Weak Part, all parts take definitive Crit DMG until the end of the fiend's turn." },
        ["common|LocalTextTable|80499000"] = new [] { "55975e659086677846fdbcf71a393bf1f746ebfd44cf0e3bceb680c9e10fcfcf", "4a6be075be0382f6ef7cd700cda500643f86b0a4abe9b94f73ad39a0b06b2e8f", "Reach 100,000 points in the Tower of Pride" },
    };

    private static readonly HashSet<string> StrictPairs2448 = new HashSet<string>(StringComparer.Ordinal)
    {
        "common|LocalTextTable|10038",
        "common|LocalTextTable|10040",
        "common|LocalTextTable|10042",
        "common|LocalTextTable|10046",
        "common|LocalTextTable|80499000",
    };

    private static readonly HashSet<string> StrictPairs2284 = new HashSet<string>(StringComparer.Ordinal)
    {
        "common|LocalTextTable|10010",
        "common|LocalTextTable|10016",
        "common|LocalTextTable|10019",
        "common|LocalTextTable|10091",
        "common|RandomBoxTextTable|33622",
    };

    private static readonly HashSet<string> StrictPairs2331 = new HashSet<string>(StringComparer.Ordinal)
    {
        "common|LocalTextTable|10069",
        "common|LocalTextTable|140077",
        "common|NameTextTable|64206",
        "common|NameTextTable|64210",
        "common|NameTextTable|64211",
        "common|NameTextTable|64212",
        "common|NameTextTable|64213",
        "common|NameTextTable|64214",
        "common|NameTextTable|64215",
        "common|NameTextTable|64216",
        "common|NameTextTable|64217",
        "common|NameTextTable|600161",
        "common|NameTextTable|6100008",
        "common|NameTextTable|51009112",
        "common|NameTextTable|51009122",
        "common|NameTextTable|51009132",
        "common|NameTextTable|51009142",
        "common|NameTextTable|51009152",
        "common|NameTextTable|51009162",
        "common|NameTextTable|51013911",
        "common|NameTextTable|51013921",
        "common|NameTextTable|51013931",
        "common|NameTextTable|51013941",
        "common|NameTextTable|51013951",
        "common|NameTextTable|51013961",
        "common|NameTextTable|55000711",
        "common|NameTextTable|55007111",
        "common|ProfileTextTable|4001092",
        "common|QuestTextTable|62026",
    };

    private static string Hash(System.IO.Stream stream)
    {
        using (var hash = System.Security.Cryptography.SHA256.Create())
        {
            return BitConverter.ToString(hash.ComputeHash(stream)).Replace("-", "").ToLowerInvariant();
        }
    }

    private static string HashText(string value)
    {
        using (var stream = new System.IO.MemoryStream(System.Text.Encoding.UTF8.GetBytes(value ?? "")))
            return Hash(stream);
    }

    private static string HashFile(string path)
    {
        using (var stream = System.IO.File.OpenRead(path))
            return Hash(stream);
    }

    internal static bool VerifyExactBuild(string gameData, string persistent)
    {
        try
        {
            var package = System.IO.Directory.GetFiles(System.IO.Path.GetDirectoryName(gameData), "*.tied.dat")
                .Select(System.IO.Path.GetFileName).OrderBy(x => x, StringComparer.Ordinal).LastOrDefault();
            var tables = System.IO.Path.Combine(persistent, "Data", "t");
            string assembly = HashFile(System.IO.Path.Combine(gameData, "Managed", "Assembly-CSharp.dll"));
            bool historical = package == "20261203001.tied.dat"
                && assembly == "1f4c8dde23cdb1f2492a47c16bf81d58e65dc8d485aa8123e579545d659be361";
            bool current = package == "20261217000.tied.dat"
                && assembly == "a7041e00131cbb213ead8193d9fddff15a5b79e7b2bccb4c16588fc9e481c9ba";
            if (!historical && !current)
                return false;
            return IsQualifiedBuildProfile(assembly, package,
                HashFile(System.IO.Path.Combine(tables, ".gamedata_filelist")),
                HashFile(System.IO.Path.Combine(tables, "9F251C63BC72551C681EE75D328FA090D56E444B")));
        }
        catch (Exception ex) when (ex is System.IO.IOException || ex is UnauthorizedAccessException || ex is ArgumentException || ex is System.Security.SecurityException)
        {
            return false;
        }
    }

    internal static bool IsQualifiedBuildProfile(string assembly, string package, string indexHash, string tableHash)
    {
        if (assembly == "1f4c8dde23cdb1f2492a47c16bf81d58e65dc8d485aa8123e579545d659be361"
            && package == "20261203001.tied.dat")
            return IsQualifiedDataPair(indexHash, tableHash);
        // Exact current tuple, qualified from complete unchanged rows/schemas for
        // fifty pairs. Seven new-source candidates remain outside this policy.
        return assembly == "a7041e00131cbb213ead8193d9fddff15a5b79e7b2bccb4c16588fc9e481c9ba"
            && package == "20261217000.tied.dat"
            && indexHash == "b9f5becb8339dcc16533a341a1e08054cb3fbe5ed4bd3bbd45ca8cea38b592d4"
            && tableHash == "123bd99a5cf214c87862fa063e823be860f88931f5902c0852f38fd1a236a83b";
    }

    internal static bool IsQualifiedDataPair(string indexHash, string tableHash)
    {
        // Qualified together; never accept arbitrary combinations of known hashes.
        return (indexHash == "d84901c7969928c21482c2b097971c5e633a6ecabf7b6a22e4e1b7088600dca6"
                && tableHash == "0f102b08ac928b9ca14d5fa0d06218f9db99cd11e785e282ecbffe8a5db1212c")
            || (indexHash == "c600768f667b853ee7f3a6a823c876e0f222077d2270500b0d6aee40fc20e68a"
                && tableHash == "f46f1d8d06b71b2395134b47e8467033dd7654fb4a7143c401931f967280f0b8");
    }

    internal static bool HasExactPairTokens(string key, string source, string target, Func<bool> confirmBuild, out bool exactPair, out string reason)
    {
        exactPair = key != null && ExactPairs.TryGetValue(key, out var candidate)
            && HashText(source) == candidate[0] && HashText(target) == candidate[1];
        if (!exactPair)
        {
            if (key != null && ExactPairs.ContainsKey(key))
            {
                reason = "Exact editorial correction must be reverified after source/target drift";
                return false;
            }
            return HasSameTokens(key, source, target, out reason);
        }
        if (confirmBuild == null || !confirmBuild())
        {
            reason = "Qualified build evidence unavailable or changed";
            return false;
        }
        return HasSameTokens(key, ExactPairs[key][2], target, out reason);
    }

	private static bool IsLayoutToken(string token)
	{
		return token == "\\n" || token == "\\r" || token == "\\t";
	}

	private static List<string> Extract(string value)
	{
		return (from Match match in TokenPattern.Matches(value ?? string.Empty)
			select match.Value).ToList();
	}
}
