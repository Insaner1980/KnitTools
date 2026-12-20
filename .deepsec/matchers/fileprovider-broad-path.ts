import type { CandidateMatch, MatcherPlugin } from "deepsec/config";
import { candidate, regexCandidates } from "./utils.js";

export const fileproviderBroadPath: MatcherPlugin = {
  slug: "fileprovider-broad-path",
  description:
    "Broad Android FileProvider path declarations that can expose more local files than intended",
  noiseTier: "precise",
  filePatterns: ["app/src/main/res/xml/**/*.xml", "app/src/main/res/xml-*/**/*.xml"],
  match(content, filePath): CandidateMatch[] {
    if (!filePath.endsWith("file_paths.xml") && !content.includes("<paths")) return [];

    const matches = regexCandidates("fileprovider-broad-path", content, [
      { regex: /<root-path\b[^>]*>/i, label: "FileProvider root-path exposes filesystem root" },
      { regex: /<external-path\b[^>]*>/i, label: "FileProvider external-path exposes shared storage" },
      {
        regex: /<(?:files-path|cache-path|external-files-path|external-cache-path|external-media-path)\b(?![^>]*\spath\s*=)[^>]*>/i,
        label: "FileProvider path omitted, exposing the base directory",
      },
    ]);
    const configuredPaths = /<(?:files-path|cache-path|external-files-path|external-cache-path|external-media-path)\b[^>]*\bpath\s*=\s*(["'])(.*?)\1[^>]*>/gis;
    for (const match of content.matchAll(configuredPaths)) {
      const segments: string[] = [];
      const path = match[2].replace(/&#(?:x([\da-fA-F]+)|(\d+));/g, (entity, hex, decimal) => {
        const point = hex == null ? Number(decimal) : Number.parseInt(hex, 16);
        return point > 0 && point <= 0x10ffff ? String.fromCodePoint(point) : entity;
      });
      for (const segment of path.trim().split("/")) {
        if (segment === ".." && segments.at(-1) !== ".." && segments.length > 0) segments.pop();
        else if (segment && segment !== ".") segments.push(segment);
      }
      if (segments.length === 0) {
        matches.push(candidate("fileprovider-broad-path", content, match.index, 'FileProvider path="." or equivalent broad directory'));
      } else if (segments[0] === "..") {
        matches.push(candidate("fileprovider-broad-path", content, match.index, "FileProvider path reaches outside its base directory"));
      }
    }
    return matches;
  },
};
