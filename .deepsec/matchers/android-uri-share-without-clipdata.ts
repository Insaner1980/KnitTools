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
    const actionMatches = [...code.matchAll(actionRegex)].filter((match) =>
      !/(?:==|!=)=?\s*$/.test(code.slice(0, match.index)) &&
      !/^\s*(?:==|!=|(?:,\s*[\w.]+\s*)*->)/.test(code.slice(match.index + match[0].length)));

    return actionMatches.flatMap((actionMatch, matchIndex) => {
      const index = actionMatch.index ?? 0;
      const apply = /^Intent\.ACTION_SEND(?:_MULTIPLE)?\s*(?:,(?:[^()]|\([^()]*\))*)?\)\s*\.\s*apply\s*\{/.exec(code.slice(index));
      const enclosing = apply ? undefined : enclosingApplyStart(code, index);
      const bodyStart = apply ? index + apply[0].length : enclosing ?? intentStart(code.slice(0, index));
      const assignedIntent = enclosing != null &&
        /\b(?:android\.content\.)?Intent\s*\(\s*\)\s*\.\s*apply\s*\{$/.test(code.slice(0, enclosing)) &&
        /(?:^|[;\n])\s*(?:this(?:@apply)?\s*\.\s*)?action\s*=\s*$/.test(code.slice(enclosing, index));
      const knownReceiver = Boolean(apply || assignedIntent);
      let bodyEnd = code.length;
      if (apply || enclosing != null) {
        bodyEnd = blockEnd(code, bodyStart);
      } else {
        const nextIndex = actionMatches[matchIndex + 1]?.index ?? code.length;
        let depth = 0;
        bodyEnd = nextIndex;
        for (const token of code.slice(index, nextIndex).matchAll(/[{}]|\bfun\s+/g)) {
          if (token[0] === "{") depth++;
          else if (token[0] === "}") depth--;
          else if (depth <= 0) {
            bodyEnd = index + token.index;
            break;
          }
        }
      }
      const fullBlock = code.slice(bodyStart, bodyEnd);
      const shareBlock = withoutUnusedFunctions(withoutNestedIntents(fullBlock));
      const bareNamed = !knownReceiver && /\b\w+\s*(?::\s*(?:android\.content\.)?Intent\??\s*)?=\s*(?:\(\s*)*(?:android\.content\.)?Intent\s*\(\s*$/.test(code.slice(0, index));
      const later = knownReceiver || bareNamed
        ? laterIntentWrites(code, assignedIntent ? bodyStart : index, bareNamed ? index + actionMatch[0].length - 1 : bodyEnd, bareNamed ? "" : shareBlock)
        : "";
      const aliasWrites = namedIntentWrites(fullBlock, "this", shareBlock);
      const streamWrite = /\bput(?:ParcelableArrayList)?Extra\s*\(\s*Intent\.EXTRA_STREAM\b/;
      const directStream = /(?<!\w)(?<!\.\s*)(?:this(?:@apply)?\s*\.\s*)?(?!Intent\s*\()(?:\w+\s*\([^()]*\)\s*\??\.\s*)*put(?:ParcelableArrayList)?Extra\s*\(\s*Intent\.EXTRA_STREAM\b/;
      if (!streamWrite.test(later) && !streamWrite.test(aliasWrites) &&
          !hasBulkStream(shareBlock, knownReceiver || bareNamed) &&
          !hasBulkStream(later, false) && !hasBulkStream(aliasWrites, false) &&
          !(knownReceiver || bareNamed ? directStream : streamWrite).test(flattenChainArguments(shareBlock))) return [];

      // Preserve source offsets when normalizing explicit writes to the apply receiver.
      const direct = withoutNestedBlocks(shareBlock);
      const implicit = /(?<!\w)(?<!\.\s*)(?:(flags|clipData)\s*=(?!=)|(addFlags|setFlags|setClipData|putExtra)\s*\()/g;
      const shadowed = [...direct.matchAll(implicit)].some((write) => {
        const name = write[1] ?? write[2];
        const end = bodyStart + write.index + (write[1]?.length ?? 0);
        return hasLocal(code.slice(0, end), name);
      });
      const receiverCode = direct.replace(
        /(?<!\w)(?<!\.\s*)this(?:@apply)?\s*\.\s*(?=(?:flags|clipData|setClipData|addFlags|setFlags|removeFlags|putExtra|putParcelableArrayListExtra|removeExtra|putExtras|replaceExtras)\b)/g,
        (prefix) => " ".repeat(prefix.length),
      );
      const flagChanges = /(?<!\w)(?<!\.\s*)(?:(addFlags|setFlags|removeFlags)\s*\(|flags\s*=(?!=)\s*([^;\r\n]+)|flags\s*(?:[+\-*/%]=|\+\+|--)|(?:\+\+|--)\s*flags\b)/g;
      // A bare FLAG_* can be a local value. Only qualified constants prove the grant.
      const namedFlag = /^Intent\.FLAG_[A-Z0-9_]+$/;
      let hasReadGrant = false;
      const flagCode = receiverCode.replace(/\bor[ \t]*\r?\n/g, (token) => token.replace(/[\r\n]/g, " "));
      for (const change of flagCode.matchAll(flagChanges)) {
        const [prefix, operation, assignment] = change;
        const argument = operation && /^([^()]*)\)/.exec(receiverCode.slice(change.index + prefix.length))?.[1];
        const flags = (argument ?? assignment ?? "").trim().split(/\s+or\s+/);
        const preservesFlags = assignment != null && flags[0] === "flags" && flags.length > 1 &&
          !hasLocal(code.slice(0, bodyStart + change.index), "flags");
        if (preservesFlags) flags.shift();
        const complete = assignment == null || endsStatement(fullBlock.slice(change.index + prefix.length));
        const knownFlags = complete && flags.every((flag) => namedFlag.test(flag));
        const readGrant = knownFlags && flags.includes("Intent.FLAG_GRANT_READ_URI_PERMISSION");
        if (operation === "addFlags") hasReadGrant ||= readGrant;
        else if (operation === "removeFlags") hasReadGrant &&= knownFlags && !readGrant;
        else hasReadGrant = readGrant || (preservesFlags && knownFlags && hasReadGrant);
      }
      const lastStreamWrite = [...receiverCode.matchAll(
        /(?<!\w)(?<!\.\s*)(?:(?:putExtra|putParcelableArrayListExtra|removeExtra)\s*\(\s*Intent\.EXTRA_STREAM\b|(?:putExtras|replaceExtras)\s*\()/g,
      )].at(-1);
      const stream = lastStreamWrite && /^putExtra\s*\(\s*Intent\.EXTRA_STREAM\s*,\s*([\w.]+)\s*\)/
        .exec(fullBlock.slice(lastStreamWrite.index));
      const assignments = [...receiverCode.matchAll(/(?<!\w)(?<!\.\s*)(?:clipData\s*=(?!=)|setClipData\s*\()/g)];
      const lastAssignment = assignments.at(-1);
      const clip = lastAssignment && assignedClipUri(fullBlock.slice(lastAssignment.index));
      // Compare capture positions, including any side effects in the ClipData arguments.
      let hasClipData = false;
      if (stream && clip && lastStreamWrite && lastAssignment && stream[1] === clip.uri) {
        const first = lastStreamWrite.index + stream[0].lastIndexOf(stream[1]);
        const second = lastAssignment.index + clip.offset;
        const start = Math.min(first, second);
        const between = withoutUnusedFunctions(fullBlock).slice(start, Math.max(first, second));
        const prefix = code.slice(0, bodyStart + start);
        hasClipData = !uriChanged(between, clip.uri, prefix) && !mayMutateUri(code, between, clip.uri, prefix);
      }
      const uncertainWrites = aliasWrites.length > 0 || [...shareBlock.matchAll(/(?:\+\+|--)\s*(?:this(?:@apply)?\s*\.\s*)?flags\b|\b(?:removeFlags\s*\(|setFlags\s*\(|flags\s*(?:[+\-*/%]?=|\+\+|--)|setClipData\s*\(|clipData\s*=|(?:putExtra|putParcelableArrayListExtra|removeExtra)\s*\(\s*Intent\.EXTRA_STREAM\b|(?:putExtras|replaceExtras)\s*\()/g)]
        .some((write) =>
          receiverCode.slice(write.index, write.index + write[0].length) !== write[0] ||
          /[)\]}]\s*\??\.\s*$/.test(shareBlock.slice(0, write.index)));
      const chained = (apply || enclosing != null) && /^\s*(?:\)\s*)*\??\./.test(code.slice(bodyEnd + 1));
      const exitsApply = hasEarlyReturn(shareBlock);
      // Calls in expression-bodied local functions may never run.
      const deferred = /\bfun\b[^;{}]*\)\s*(?::[^;={}\r\n]+)?\s*=(?!=)/.test(direct);
      const hasControlFlow = later.length > 0 || chained || exitsApply || deferred || /\b(?:if|else|when|for|while|do|return|throw)\b|&&|\|\||\?:/.test(receiverCode);
      if (knownReceiver && hasReadGrant && hasClipData && !shadowed && !uncertainWrites && !hasControlFlow) return [];

      const listStream = lastStreamWrite?.[0].startsWith("putParcelableArrayListExtra");
      const issue = !knownReceiver || shadowed || hasControlFlow || uncertainWrites || (hasReadGrant && listStream)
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

function hasBulkStream(code: string, directOnly: boolean): boolean {
  const calls = directOnly
    ? /(?<!\w)(?<!\.\s*)(?:this(?:@apply)?\s*\.\s*)?(?:putExtras|replaceExtras)\s*\(/g
    : /\b(?:putExtras|replaceExtras)\s*\(/g;
  for (const call of code.matchAll(calls)) {
    const start = call.index + call[0].length;
    const end = blockEnd(code, start, "(", ")");
    const payload = code.slice(start, end);
    for (const key of payload.matchAll(/\bIntent\s*\.\s*EXTRA_STREAM\b/g)) {
      let before = payload.slice(0, key.index).trimEnd();
      let after = payload.slice(key.index + key[0].length).trimStart();
      while (before.endsWith("(") && after.startsWith(")")) {
        if (/[\w\]`]\s*\($/.test(before)) break;
        before = before.slice(0, -1).trimEnd();
        after = after.slice(1).trimStart();
      }
      if (/\bput\w*\s*\($/.test(before) && after.startsWith(",")) return true;
      if (/^to\b/.test(after)) {
        const local = /\b(?:val|var)\s+(\w+)\s*(?::[^;={}]+)?=\s*\(*\s*$/.exec(before);
        const pair = /^to\s+\w+(?:\s*\))*/.exec(after);
        if (!local || !pair || after.split(/\W+/).includes(local[1])) return true;
        const tail = after.slice(pair[0].length);
        if (!/^\s*}/.test(tail) && !endsStatement(tail)) return true;
      }
      if (before.endsWith("[") && /^\]\s*=(?!=)/.test(after)) return true;
    }
  }
  return false;
}

function blockEnd(code: string, start: number, open = "{", close = "}"): number {
  let depth = 0;
  for (let cursor = start; cursor < code.length; cursor++) {
    if (code[cursor] === open) depth++;
    if (code[cursor] === close && --depth < 0) return cursor;
  }
  return code.length;
}

function hasEarlyReturn(code: string): boolean {
  const tokens = /\bfun\s+[^;{}=]*\{|\breturn\b(?!@)|\breturn@apply\b/g;
  let token;
  while ((token = tokens.exec(code))) {
    if (!token[0].startsWith("fun")) return true;
    tokens.lastIndex = blockEnd(code, tokens.lastIndex) + 1;
  }
  return false;
}

function isLastExpression(before: string, after: string): boolean {
  // All closing parentheses must belong to grouping at the start of the statement.
  const prefix = /(?:^|[;\r\n])\s*(?:\(\s*)*$/.exec(before);
  return !!prefix && /^[\s)]*(?:;[\s;]*)?$/.test(after) &&
    prefix[0].split("(").length === after.split(")").length;
}

function laterIntentWrites(code: string, start: number, end: number, body: string): string {
  const declaration = /\b(\w+)\s*(?::\s*(?:android\.content\.)?Intent\??\s*)?=\s*(?:\(\s*)*(?:android\.content\.)?Intent\s*\(\s*(?:\)\s*\.\s*apply\s*\{\s*)?$/
    .exec(code.slice(0, start));
  let receivers = receiverNames("{" + body + "}", "this");
  receivers.delete("this");
  if (declaration) receivers.add(declaration[1]);
  const open: number[] = [];
  for (const brace of code.slice(0, start).matchAll(/[{}]/g)) {
    if (brace[0] === "{") open.push(brace.index);
    else open.pop();
  }
  if (open.at(-1) === start - 1) open.pop();

  let offset = end + 1;
  let stop = blockEnd(code, offset);
  const chainedWrite = (tail: string) => /^\s*(?:\)\s*)*\??\./.test(tail)
    ? tail.trimStart().split(/;|\r?\n(?!\s*\??\.)/, 1)[0] : "";
  let result = chainedWrite(code.slice(offset, stop));
  // A run expression can return the share even when it has no local name.
  let expression = /(?:android\.content\.)?Intent\s*\(\s*(?:\)\s*\.\s*apply\s*\{\s*)?$/.exec(code.slice(0, start))?.index;
  while (receivers.size || expression != null) {
    const segment = withoutUnusedFunctions(code.slice(offset, stop));
    for (const name of receivers) result += namedIntentWrites(segment, name);
    const brace = open.pop();
    if (brace == null) break;
    const run = /\brun\s*$/.exec(code.slice(0, brace));
    if (!run) break;
    const direct = expression != null && isLastExpression(code.slice(brace + 1, expression), segment);
    const returned = /\b(\w+)([\s);]*)$/.exec(segment);
    const returnsShare = direct || (returned && isLastExpression(segment.slice(0, returned.index), returned[2]) &&
      [...receivers].some((name) => receiverNames(segment.slice(0, returned.index), name).has(returned[1])));

    // Resolve transfers before dropping names local to this run block.
    const escaped = new Set<string>();
    for (const name of receivers) {
      for (const alias of receiverNames("{" + segment + "}", name)) escaped.add(alias);
    }
    const local = withoutNestedBlocks(code.slice(brace + 1, start));
    for (const binding of local.matchAll(/\b(?:val|var)\s+(\w+)/g)) escaped.delete(binding[1]);
    receivers = escaped;
    offset = stop + 1;
    stop = blockEnd(code, offset);
    expression = returnsShare ? run.index : undefined;
    if (returnsShare) {
      const binding = /\b(\w+)\s*(?::\s*(?:android\.content\.)?Intent\??\s*)?=\s*(?:\(\s*)*$/.exec(code.slice(0, run.index));
      if (binding) receivers.add(binding[1]);
      result += chainedWrite(code.slice(offset, stop));
    }
  }
  return result;
}

function receiverNames(bindings: string, receiver: string, captureStart = 0): Set<string> {
  const names = new Set([receiver]);
  const scopes: Map<string, boolean>[] = [];
  const conditional = /(?:(?:\b(?:if|when|while|for|catch)\s*\([^;{}]*\)|\b(?:else|try))(?:\s+[\w.]+)?|->)\s*$/;
  const branches: boolean[] = [];
  const tokens = /[{}]|(?<!\w)(?<!\.\s*)(?:(val|var)\s+)?(\w+)\s*(?::\s*[\w.]+\??\s*)?=\s*(?:\(\s*)*((?:android\.content\.)?Intent\s*\([^()]*\)|\w+(?:\s*\.\s*\w+)*)(?:@apply)?(?:\s*\))*(?=\s*(?:;|}|$)|[ \t]*[\r\n])/g;
  for (const token of bindings.matchAll(tokens)) {
    if (token[0] === "{") {
      scopes.push(new Map());
      const before = bindings.slice(0, token.index);
      const deferred = /\bfun\s+[^;{}]*$/.test(before) && blockEnd(bindings, token.index + 1) < bindings.length;
      branches.push(deferred || conditional.test(before));
    } else if (token[0] === "}") {
      branches.pop();
      for (const [name, wasAlias] of scopes.pop() ?? []) {
        if (wasAlias) names.add(name);
        else names.delete(name);
      }
    } else {
      const [, declaration, name] = token;
      const source = token[3].replace(/\s/g, "");
      const scope = scopes.at(-1);
      if (declaration && scope && !scope.has(name)) scope.set(name, names.has(name));
      if (name === receiver && token.index < captureStart) {
        names.add(receiver);
        names.add(source);
      } else if (names.has(source)) names.add(name);
      else if (declaration && scope) names.delete(name);
      else if (!branches.includes(true) && !conditional.test(bindings.slice(0, token.index))) {
        names.delete(name);
      }
    }
  }
  return names;
}

function withoutUnusedFunctions(code: string): string {
  const functions = /\bfun\s+(\w+)\s*\([^{};]*\)\s*(?::[^;={}]+)?\s*\{/g;
  let match;
  while ((match = functions.exec(code))) {
    const end = blockEnd(code, functions.lastIndex) + 1;
    const outside = code.slice(0, match.index) + " " + code.slice(end);
    if (!outside.split(/\W+/).includes(match[1])) {
      code = code.slice(0, match.index) + code.slice(match.index, end).replace(/[^\r\n]/g, " ") + code.slice(end);
    }
    functions.lastIndex = end;
  }
  return code;
}

function flattenChainArguments(code: string): string {
  const starts: number[] = [];
  const result = code.split("");
  for (const token of code.matchAll(/[()]/g)) {
    if (token[0] === "(") {
      starts.push(token.index);
      continue;
    }
    const start = starts.pop();
    if (start == null || !/^\s*\??\./.test(code.slice(token.index + 1))) continue;
    for (let i = start + 1; i < token.index; i++) {
      if (result[i] === "(" || result[i] === ")") result[i] = " ";
    }
  }
  return result.join("");
}

function namedIntentWrites(code: string, receiver: string, visible = code): string {
  const tail = withoutUnusedFunctions(code);
  const bindings = visible === code ? tail : tail.replace(/\bthis\b/g, (value, offset) =>
    visible.startsWith(value, offset) ? value : "null");
  const targetsReceiver = (name: string, index: number) =>
    name !== "this" && receiverNames(bindings.slice(0, index), receiver).has(name);
  const writes = /(?:\+\+|--)\s*(\w+)\s*\.\s*flags\b|\b(\w+)\s*\??\.\s*(?:\w+\s*\([^()]*\)\s*\??\.\s*)*(?:(?:setFlags|removeFlags|setClipData|putExtra|putParcelableArrayListExtra|removeExtra|putExtras|replaceExtras)\s*\([^)]*\)|(?:clipData|flags)\s*[+\-*/%]?=(?!=)|flags\s*(?:\+\+|--))/g;
  const scoped = [...tail.matchAll(/\b(?:(\w+)\s*\??\.\s*(?:apply|run|also|let)|with\s*\(\s*(\w+)\s*\))\s*\{/g)]
    .filter((call) => targetsReceiver(call[1] ?? call[2], call.index))
    .map((call) => tail.slice(call.index, blockEnd(tail, call.index + call[0].length)))
    .join(" ");
  return scoped + [...flattenChainArguments(tail).matchAll(writes)]
    .filter((write) => targetsReceiver(write[1] ?? write[2], write.index))
    .map((write) => {
      const bulk = /\b(?:putExtras|replaceExtras)\s*\(/.exec(write[0]);
      if (!bulk) return write[0];
      const start = write.index + bulk.index + bulk[0].length;
      return tail.slice(write.index, blockEnd(tail, start, "(", ")") + 1);
    }).join(" ");
}

function intentStart(prefix: string): number {
  const assigned = /\b(\w+)\s*\.\s*(?:action\s*=|setAction\s*\()\s*$/.exec(prefix);
  if (assigned) {
    const declarations = /\b(\w+)\s*(?::\s*(?:android\.content\.)?Intent\??\s*)?=\s*(?:\(\s*)*(?:android\.content\.)?Intent\s*\(/g;
    const declaration = [...prefix.matchAll(declarations)].reverse().find((match) => match[1] === assigned[1]);
    if (declaration) {
      const earlier = prefix.slice(declaration.index);
      const initialization = earlier.slice(declaration[0].length);
      const own = /^\s*\)\s*\.\s*(?:apply\s*\{|\s*put(?:ParcelableArrayList)?Extra\s*\(\s*Intent\.EXTRA_STREAM\b)/.exec(initialization);
      if (own) {
        const start = declaration.index + declaration[0].length;
        if (!own[0].endsWith("{")) return start;
        if (/(?<!\w)(?<!\.\s*)put(?:ParcelableArrayList)?Extra\s*\(\s*Intent\.EXTRA_STREAM\b/.test(initialization)) {
          return start + own[0].length;
        }
      }
      const writes = /\b(\w+)\s*\.\s*put(?:ParcelableArrayList)?Extra\s*\(\s*Intent\.EXTRA_STREAM\b/g;
      if ([...earlier.matchAll(writes)].some((write) => write[1] === assigned[1])) return declaration.index;
    }
  }
  const chained = /\bIntent\s*\([^;{}]*\)\s*\.\s*setAction\s*\(\s*$/.exec(prefix);
  return chained?.index ?? prefix.length;
}

function enclosingApplyStart(code: string, index: number): number | undefined {
  let depth = 0;
  for (let cursor = index - 1; cursor >= 0; cursor--) {
    if (code[cursor] === "}") depth++;
    if (code[cursor] !== "{") continue;
    if (depth > 0) {
      depth--;
    } else if (/\.\s*apply\s*$/.test(code.slice(0, cursor))) {
      return cursor + 1;
    }
  }
  return undefined;
}

function expressionBody(code: string, start: number): string {
  const expression = code.slice(start).trimStart();
  let depth = 0;
  for (const token of expression.matchAll(/[(){}[\];\r\n]/g)) {
    if ("([{".includes(token[0])) depth++;
    else if (depth === 0) return expression.slice(0, token.index);
    else if (")]}".includes(token[0])) depth--;
  }
  return expression;
}

function callBindings(signature: string, args: string, uri: string): string {
  const parameters = /\bfun\s+\w+\s*\(([^()]*)\)/.exec(signature)?.[1];
  if (!parameters) return "";
  const values = /^[^()]*\)/.exec(args)?.[0].slice(0, -1).split(",") ?? [];
  const parsed = values.map((value) => /^\s*(?:(\w+)\s*=\s*)?([\w.]+)\s*$/.exec(value));
  const owner = uri.slice(0, Math.max(0, uri.lastIndexOf("."))) || uri;
  return parameters.split(",").map((parameter, index) => {
    const name = parameter.split(":")[0].trim();
    const named = parsed.find((value) => value?.[1] === name);
    const positional = parsed[index];
    const value = named?.[2] ?? (positional?.[1] ? undefined : positional?.[2]);
    // Unresolved arguments can still refer to the captured owner.
    return "\nval " + name + " = " + (value ?? owner) + "\n";
  }).join("");
}

function mayMutateUri(code: string, between: string, uri: string, prefix: string): boolean {
  const calls = /(?<!\w)(?<!\.\s*)(?:this(?:@\w+)?\s*\.\s*)?(\w+)\s*(?:\??\.\s*invoke\s*)?\(/g;
  const declarations = [...code.matchAll(/\b(?:val|var)\s+(\w+)\s*(?::\s*[^;={}]+)?=\s*\{|\bfun\s+(\w+)\s*\([^{};]*\)\s*(?::[^;={}]+)?\s*(?:\{|=)/g)];
  const pending: { body: string; context: string }[] = [];
  const seen = new Set<string>();
  const parts = uri.replace(/^this\./, "").split(".");
  function enqueue(source: string, context: string) {
    for (const call of source.matchAll(calls)) {
      for (const declaration of declarations) {
        if ((declaration[1] ?? declaration[2]) !== call[1]) continue;
        const args = source.slice(call.index + call[0].length);
        const bound = context + source.slice(0, call.index) + callBindings(declaration[0], args, uri);
        const aliases = parts.slice(0, -1).map((_, index) =>
          [...receiverNames(bound, parts.slice(0, index + 1).join("."), bound.length)].sort());
        const key = JSON.stringify([declaration.index, aliases]);
        if (seen.has(key)) continue;
        seen.add(key);
        const start = declaration.index + declaration[0].length;
        const body = declaration[0].endsWith("=")
          ? expressionBody(code, start)
          : code.slice(start, blockEnd(code, start));
        pending.push({ body: withoutUnusedFunctions(body), context: bound });
      }
    }
  }
  enqueue(between, prefix);
  for (const task of pending) {
    if (uriChanged(task.body, uri, task.context)) return true;
    enqueue(task.body, task.context + "\n");
  }
  return false;
}

function uriChanged(between: string, captured: string, prefix = ""): boolean {
  const uri = captured.replace(/^this\./, "");
  const root = uri.split(".")[0];
  for (const binding of between.matchAll(/\b(?:val|var)\s*(?:\(([^)]*)\)|\b(\w+))/g)) {
    if (binding[2] === root || bindsName(binding[1], root)) return true;
  }
  const writes = between.replace(/\bthis(?:@\w+)?\s*\.\s*/g, "");
  return [...writes.matchAll(/\b(\w+(?:\s*\.\s*\w+)*)\s*(?:=(?!=)|[+\-*/%]=|\+\+|--)/g)]
    .some((write) => {
      const target = write[1].replace(/\s/g, "");
      const [owner, ...path] = target.split(".");
      if (path.length) {
        const parts = uri.split(".");
        for (let i = 1; i < parts.length; i++) {
          const base = parts.slice(0, i).join(".");
          if ((uri + ".").startsWith(base + "." + path.join(".") + ".") &&
            receiverNames(prefix + writes.slice(0, write.index), base, prefix.length).has(owner)) return true;
        }
      }
      if ((uri + ".").startsWith(target + ".")) return true;
      if (!uri.includes(".") || !writes.slice(0, write.index).includes("{")) return false;
      const property = target.replace(/^this\./, "");
      return ("." + uri + ".").includes("." + property + ".");
    });
}

function assignedClipUri(statement: string): { uri: string; offset: number } | undefined {
  const match = /^(clipData\s*=|setClipData\s*\()\s*ClipData\.(?:newRawUri\s*\([^,]*,|newUri\s*\([^,]*,[^,]*,)\s*([\w.]+)\s*\)/.exec(statement);
  if (!match) return undefined;
  let tail = statement.slice(match[0].length);
  if (match[1].startsWith("setClipData")) {
    const close = /^\s*\)/.exec(tail);
    if (!close) return undefined;
    tail = tail.slice(close[0].length);
  }
  return endsStatement(tail) ? { uri: match[2], offset: match[0].lastIndexOf(match[2]) } : undefined;
}

function endsStatement(tail: string): boolean {
  if (/^\s*(?:$|;)/.test(tail)) return true;
  if (/^[ \t]*[\r\n]\s*(?:val|var|fun)\b/.test(tail)) return true;
  // A new receiver assignment or call is distinct from a continued Kotlin expression.
  return /^[ \t]*[\r\n]\s*(?!(?:and|or|xor|shl|shr|ushr)\b)\w+\s*(?:=(?!=)|\(|\??\.|\{|@apply\s*\.)/.test(tail);
}

function bindsName(bindings: string | undefined, name: string): boolean {
  return bindings?.split(",").some((part) => part.trim().split(":")[0].trim() === name) ?? false;
}

function hasLocal(prefix: string, name: string): boolean {
  let depth = 0;
  const tokens = [...prefix.matchAll(/[{}]|\b(?:val|var|fun)\s+(\w+)|\b(?:val|var)\s*\(([^)]*)\)/g)];
  for (const token of tokens.reverse()) {
    if (token[0] === "}") depth++;
    else if (token[0] === "{") {
      if (depth > 0) depth--;
      else {
        const parameters = /\bfun\s+[^{};()]*\(([^{};]*)\)[^{};]*$/.exec(prefix.slice(0, token.index));
        if (parameters && bindsName(parameters[1], name)) return true;
      }
    }
    else if (depth === 0 && (token[1] === name || bindsName(token[2], name))) return true;
  }
  return false;
}

// Only explicit nested Intent receivers get their own scan. A run block can still mutate the outer intent.
function withoutNestedIntents(code: string): string {
  let depth = 0;
  return code.replace(/\bIntent\s*\((?:[^()]|\([^()]*\))*\)\s*\.\s*apply\s*\{|[\s\S]/g, (token) => {
    if (token.length > 1 || (depth > 0 && token === "{")) depth++;
    if (depth === 0) return token;
    if (token === "}") depth--;
    return token.replace(/[^\r\n]/g, " ");
  });
}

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
