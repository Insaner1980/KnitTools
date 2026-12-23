import type { CandidateMatch, MatcherPlugin } from "deepsec/config";
import { candidate, isTestFile, kotlinStructuralCode } from "./utils.js";

const sensitiveWords =
  "(?:ravelry|oauth|token|credential|secret|password|billing|purchase|project|projectId|counter|count|pattern|instruction|voice|transcript)";

export const sensitiveAndroidLog: MatcherPlugin = {
  slug: "sensitive-android-log",
  description:
    "Android log statements that may disclose user project data, billing state, voice transcripts, or credentials",
  noiseTier: "normal",
  filePatterns: ["app/src/main/java/**/*.kt"],
  match(content, filePath): CandidateMatch[] {
    if (isTestFile(filePath)) return [];
    const logCallRegex = /\b(?:Log|android\.util\.Log)\.(?:v|d|i|w|e|wtf|println)\s*\(/g;
    const sensitiveRegex = new RegExp(sensitiveWords, "i");

    const code = kotlinStructuralCode(content);
    return [...code.matchAll(logCallRegex)].flatMap((logMatch) => {
      const index = logMatch.index ?? 0;
      const openIndex = index + logMatch[0].length - 1;
      const call = content.slice(index, logCallEnd(code, openIndex));
      if (!sensitiveRegex.test(call)) return [];

      return [candidate("sensitive-android-log", content, index, "Sensitive term in Android log call")];
    });
  },
};

function logCallEnd(code: string, openIndex: number): number {
  let depth = 0;
  for (let index = openIndex; index < code.length; index++) {
    if (code[index] === "(") depth++;
    if (code[index] === ")" && --depth === 0) return index + 1;
  }
  return code.length;
}
