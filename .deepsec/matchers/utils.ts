import type { CandidateMatch } from "deepsec/config";

export function isTestFile(filePath: string): boolean {
  return /(?:^|[\\/])(?:test|androidTest|__tests__)(?:[\\/])|[._-](?:test|spec)\./i.test(filePath);
}

export function lineNumberAt(content: string, index: number): number {
  return content.slice(0, index).split(/\r\n|\r|\n/).length;
}

export function snippetAroundLine(content: string, lineNumber: number, context = 3): string {
  const lines = content.split(/\r\n|\r|\n/);
  const start = Math.max(0, lineNumber - context - 1);
  const end = Math.min(lines.length, lineNumber + context);
  return lines.slice(start, end).join("\n");
}

export function candidate(
  slug: string,
  content: string,
  index: number,
  matchedPattern: string,
): CandidateMatch {
  const lineNumber = lineNumberAt(content, index);
  return {
    vulnSlug: slug,
    lineNumbers: [lineNumber],
    snippet: snippetAroundLine(content, lineNumber),
    matchedPattern,
  };
}

export function regexCandidates(
  slug: string,
  content: string,
  patterns: Array<{ regex: RegExp; label: string }>,
  searchContent = content,
): CandidateMatch[] {
  const matches: CandidateMatch[] = [];

  for (const { regex, label } of patterns) {
    const flags = regex.flags.includes("g") ? regex.flags : `${regex.flags}g`;
    const globalRegex = new RegExp(regex.source, flags);
    for (const match of searchContent.matchAll(globalRegex)) {
      matches.push(candidate(slug, content, match.index ?? 0, label));
    }
  }

  return matches;
}

export function kotlinStructuralCode(content: string): string {
  const tokens = /\/\*|\/\/[^\r\n]*|`[^`\r\n]*`|"""|"|'/g;
  let code = "";
  let offset = 0;
  for (let match = tokens.exec(content); match; match = tokens.exec(content)) {
    const start = match.index;
    const interpolations: Array<{ start: number; end: number }> = [];
    const end = match[0] === "/*"
      ? kotlinCommentEnd(content, start)
      : match[0].startsWith("//") || match[0].startsWith("`")
        ? tokens.lastIndex
        : kotlinStringEnd(content, start, match[0], (start, end) => interpolations.push({ start, end }));
    code += content.slice(offset, start);
    let maskedOffset = start;
    for (const interpolation of interpolations) {
      code += content.slice(maskedOffset, interpolation.start).replace(/[^\r\n]/g, " ");
      code += "{" + kotlinStructuralCode(content.slice(interpolation.start + 1, interpolation.end - 1)) + "}";
      maskedOffset = interpolation.end;
    }
    code += content.slice(maskedOffset, end).replace(/[^\r\n]/g, " ");
    offset = end;
    tokens.lastIndex = end;
  }
  return code + content.slice(offset);
}

function kotlinCommentEnd(content: string, start: number): number {
  const comments = /\/\*|\*\//g;
  comments.lastIndex = start + 2;
  let depth = 1;
  for (let token = comments.exec(content); token; token = comments.exec(content)) {
    depth += token[0] === "/*" ? 1 : -1;
    if (depth === 0) return comments.lastIndex;
  }
  return content.length;
}

function kotlinStringEnd(
  content: string,
  start: number,
  quote: string,
  onTemplate?: (start: number, end: number) => void,
): number {
  for (let index = start + quote.length; index < content.length; index++) {
    if (quote !== '"""' && content[index] === "\\") {
      index++;
    } else if (content.startsWith(quote, index)) {
      let end = index + quote.length;
      if (quote === '"""') {
        while (content[end] === '"') end++;
      }
      return end;
    } else if (quote !== "'" && content.startsWith("${", index)) {
      const end = kotlinTemplateEnd(content, index + 2);
      if (content[end - 1] === "}") onTemplate?.(index + 1, end);
      index = end - 1;
    }
  }
  return content.length;
}

function kotlinTemplateEnd(content: string, start: number): number {
  const tokens = /\/\*|\/\/[^\r\n]*|`[^`\r\n]*`|"""|"|'|[{}]/g;
  tokens.lastIndex = start;
  let depth = 1;
  for (let token = tokens.exec(content); token; token = tokens.exec(content)) {
    if (token[0] === "{") {
      depth++;
    } else if (token[0] === "}") {
      if (--depth === 0) return tokens.lastIndex;
    } else if (token[0] === "/*") {
      tokens.lastIndex = kotlinCommentEnd(content, token.index);
    } else if (!token[0].startsWith("//") && !token[0].startsWith("`")) {
      tokens.lastIndex = kotlinStringEnd(content, token.index, token[0]);
    }
  }
  return content.length;
}

export function kotlinClassHeaderCode(content: string): string {
  const code = kotlinStructuralCode(content);
  const characters = code.split("");
  for (const declaration of code.matchAll(/\bclass\s+\w+/g)) {
    let parentheses = 0;
    let generics = 0;
    for (let index = declaration.index + declaration[0].length; index < code.length; index++) {
      const char = code[index];
      if (parentheses === 0 && (char === "{" || char === ";" || (char === ":" && generics === 0))) break;
      if (parentheses === 0 && generics === 0 && char === "\n" &&
          /^\s*(?!(?:(?:(?:private|protected|internal|public|actual|expect)\s+)*constructor|where)\b)[A-Za-z_]/.test(code.slice(index + 1))) break;
      if (char === "(") parentheses++;
      if (parentheses > 0 && char !== "\r" && char !== "\n") characters[index] = " ";
      if (char === ")") parentheses--;
      if (parentheses === 0 && char === "<") generics++;
      if (parentheses === 0 && char === ">" && code[index - 1] !== "-") generics--;
    }
  }
  return characters.join("");
}
