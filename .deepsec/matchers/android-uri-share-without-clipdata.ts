import type { CandidateMatch, MatcherPlugin } from "deepsec/config";
import { candidate, isTestFile, kotlinStructuralCode } from "./utils.js";

export const androidUriShareWithoutClipData: MatcherPlugin = {
  slug: "android-uri-share-without-clipdata",
  description:
    "ACTION_SEND content URI shares that should pair EXTRA_STREAM with read grants and ClipData",
  noiseTier: "normal",
  filePatterns: ["app/src/main/java/**/*.kt"],
  match(content, filePath): CandidateMatch[] {
    if (isTestFile(filePath)) return [];
    const actionRegex = /\bIntent\.ACTION_SEND(?:_MULTIPLE)?\b/g;
    const code = kotlinStructuralCode(content);
    const actionMatches = [...code.matchAll(actionRegex)];

    return actionMatches.flatMap((actionMatch, matchIndex) => {
      const index = actionMatch.index ?? 0;
      const nextIndex = actionMatches[matchIndex + 1]?.index ?? content.length;
      let depth = 0;
      let endIndex = nextIndex;
      for (const token of code.slice(index, nextIndex).matchAll(/[{}]|\bfun\s+/g)) {
        if (token[0] === "{") depth++;
        else if (token[0] === "}") depth--;
        else if (depth <= 0) {
          endIndex = index + token.index;
          break;
        }
      }
      const apply = /^Intent\.ACTION_SEND(?:_MULTIPLE)?\s*\)\s*\.apply\s*\{/.exec(code.slice(index, endIndex));
      const bodyStart = apply ? index + apply[0].length : index;
      let bodyEnd = endIndex;
      if (apply) {
        let braces = 1;
        for (const token of code.slice(bodyStart, endIndex).matchAll(/[{}]/g)) {
          braces += token[0] === "{" ? 1 : -1;
          if (braces === 0) {
            bodyEnd = bodyStart + token.index;
            break;
          }
        }
      }
      const shareBlock = code.slice(bodyStart, bodyEnd);
      if (!shareBlock.includes("Intent.EXTRA_STREAM")) return [];

      // Preserve source offsets when normalizing explicit writes to the apply receiver.
      const receiverCode = withoutNestedBlocks(shareBlock).replace(
        /(?<![\w.])this\s*\.\s*(?=(?:flags|clipData|addFlags|setFlags|removeFlags|putExtra|removeExtra|putExtras|replaceExtras)\b)/g,
        (prefix) => " ".repeat(prefix.length),
      );
      const shadowed = /\b(?:val|var)\s+(?:flags|clipData)\b/.test(receiverCode);
      const flagChanges = /(?<![\w.])(?:(addFlags|setFlags|removeFlags)\s*\(|flags\s*=(?!=)\s*([^;\r\n]+))/g;
      const readFlag = "FLAG_GRANT_READ_URI_PERMISSION";
      const namedFlag = /^(?:Intent\.)?FLAG_[A-Z_]+$/;
      let hasReadGrant = false;
      for (const change of receiverCode.matchAll(flagChanges)) {
        const [prefix, operation, assignment] = change;
        const argument = operation && /^([^()]*)\)/.exec(receiverCode.slice(change.index + prefix.length))?.[1];
        const flags = (argument ?? assignment ?? "").trim().split(/\s+or\s+/);
        const knownFlags = flags.every((flag) => namedFlag.test(flag));
        const readGrant = knownFlags && flags.some((flag) => flag === readFlag || flag === `Intent.${readFlag}`);
        if (operation === "addFlags") hasReadGrant ||= readGrant;
        else if (operation === "removeFlags") hasReadGrant &&= knownFlags && !readGrant;
        else hasReadGrant = readGrant;
      }
      const lastStreamWrite = [...receiverCode.matchAll(
        /(?<![\w.])(?:(?:putExtra|removeExtra)\s*\(\s*Intent\.EXTRA_STREAM\b|(?:putExtras|replaceExtras)\s*\()/g,
      )].at(-1);
      const streamUri = lastStreamWrite && /^putExtra\s*\(\s*Intent\.EXTRA_STREAM\s*,\s*([\w.]+)\s*\)/
        .exec(receiverCode.slice(lastStreamWrite.index))?.[1];
      const assignments = [...receiverCode.matchAll(/(?<![\w.])clipData\s*=(?!=)/g)];
      const lastAssignment = assignments.at(-1);
      const clipUri = lastAssignment && /^\bclipData\s*=\s*ClipData\.(?:newRawUri\s*\([^,]*,|newUri\s*\([^,]*,[^,]*,)\s*([\w.]+)\s*\)/
        .exec(receiverCode.slice(lastAssignment.index))?.[1];
      // Only a direct same-URI assignment is enough to dismiss this review candidate.
      const hasClipData = streamUri != null && clipUri === streamUri &&
        ![...shareBlock.matchAll(/\b([\w.]+)\s*(?:=(?!=)|\+=|-=|\+\+|--)/g)].some((write) =>
          write[1] === streamUri && lastStreamWrite != null && lastAssignment != null &&
          write.index > Math.min(lastStreamWrite.index, lastAssignment.index) &&
          write.index < Math.max(lastStreamWrite.index, lastAssignment.index));
      const uncertainWrites = [...shareBlock.matchAll(/\b(?:removeFlags\s*\(|setFlags\s*\(|flags\s*=|clipData\s*=|(?:putExtra|removeExtra)\s*\(\s*Intent\.EXTRA_STREAM\b|(?:putExtras|replaceExtras)\s*\()/g)]
        .some((write) => receiverCode.slice(write.index, write.index + write[0].length) !== write[0]);
      const hasControlFlow = /\b(?:if|else|when|for|while|do|return|throw)\b|&&|\|\||\?:/.test(receiverCode);
      if (apply && hasReadGrant && hasClipData && !shadowed && !uncertainWrites && !hasControlFlow) return [];

      const issue = shadowed || hasControlFlow || uncertainWrites
        ? "EXTRA_STREAM content URI share without a proven unconditional read grant and ClipData assignment"
        : hasReadGrant
          ? "EXTRA_STREAM content URI share without ClipData"
          : "EXTRA_STREAM content URI share without FLAG_GRANT_READ_URI_PERMISSION";

      return [
        candidate(
          "android-uri-share-without-clipdata",
          content,
          index,
          issue,
        ),
      ];
    });
  },
};

function withoutNestedBlocks(code: string): string {
  let depth = 0;
  return code.replace(/[\s\S]/g, (character) => {
    if (character === "{") depth++;
    if (character === "}") {
      depth--;
      return " ";
    }
    return depth === 0 || /[\r\n]/.test(character) ? character : " ";
  });
}
