import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { test } from "node:test";
import { androidExportedComponent } from "./android-exported-component.js";
import { androidIntentInputSurface } from "./android-intent-input-surface.js";
import { androidKotlinEntrypointSurface } from "./android-kotlin-entrypoint-surface.js";
import { androidUriShareWithoutClipData } from "./android-uri-share-without-clipdata.js";
import { fileproviderBroadPath } from "./fileprovider-broad-path.js";
import { knitToolsFileUriSurface } from "./knittools-file-uri-surface.js";
import { ravelryFirebaseCallableSurface } from "./ravelry-firebase-callable-surface.js";
import { ravelryCredentialSurface } from "./ravelry-credential-surface.js";
import { sensitiveAndroidLog } from "./sensitive-android-log.js";
import { widgetMutationSurface } from "./widget-mutation-surface.js";

const productionPath = "app/src/main/java/com/finnvek/knittools/Surface.kt";

test("quoted identifiers cannot hide later log calls", () => {
  const content = "fun `don't log`() { Log.d(tag, projectId) }";
  assert.equal(sensitiveAndroidLog.match(content, productionPath).length, 1);
});

test("widget mutations ignore sample strings and comments", () => {
  const content = 'val example = "updateAppWidgetState(context)" // consumeLaunchId()\nupdatePreferencesSafely()';
  assert.equal(widgetMutationSurface.match(content, productionPath).length, 1);
});

test("raw string ending in a quote does not hide the next share", () => {
  const content = 'val sample = """value""""\nIntent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri) }';
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
});

test("a nested share does not hide a later stream on its enclosing intent", () => {
  for (const outer of ["Intent(Intent.ACTION_SEND).apply {", "Intent().apply { action = Intent.ACTION_SEND"]) {
    const content = `${outer}
  val inner = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  putExtra(Intent.EXTRA_STREAM, uri)
}`;
    assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath)
      .map((match) => match.lineNumbers), [[1]]);
  }
});

test("stream identity depends on the entire URI receiver chain", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, holder.item.uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", holder.item.uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  for (const target of ["holder", "holder.item", "holder . item", "holder.item.uri"]) {
    const changed = safe.replace("addFlags", target + " = replacement; addFlags");
    assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1, target);
  }
});

test("qualified writes across whitespace belong to their own receiver", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  for (const method of ["addFlags", "clipData"]) {
    const other = safe.replace(method, "other.\n  " + method);
    assert.equal(androidUriShareWithoutClipData.match(other, productionPath).length, 1, method);
    assert.deepEqual(androidUriShareWithoutClipData.match(safe.replace(method, "this.\n  " + method), productionPath), []);
  }
  const changed = safe.replace("addFlags", "putExtra(Intent.EXTRA_STREAM, other); other. putExtra(Intent.EXTRA_STREAM, uri); addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("only an independent nested intent owns its stream", () => {
  for (const nested of ["Intent(Intent.ACTION_SEND).apply {", "Intent().apply { action = Intent.ACTION_SEND;"]) {
    const content = `Intent(Intent.ACTION_SEND).apply {
      ${nested} putExtra(Intent.EXTRA_STREAM, uri) }
    }`;
    assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath).map((m) => m.lineNumbers), [[2]]);
  }
  const run = "Intent(Intent.ACTION_SEND).apply { run { putExtra(Intent.EXTRA_STREAM, uri) } }";
  assert.equal(androidUriShareWithoutClipData.match(run, productionPath).length, 1);
});

test("outer local variables shadow only implicit assignments", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  for (const name of ["flags", "clipData"]) {
    const prefix = `fun share() { var ${name} = original; `;
    assert.equal(androidUriShareWithoutClipData.match(prefix + safe + " }", productionPath).length, 1);
    const explicit = safe.replace(name, "this." + name);
    assert.deepEqual(androidUriShareWithoutClipData.match(prefix + explicit + " }", productionPath), []);
    assert.deepEqual(androidUriShareWithoutClipData.match(prefix + " }\n" + safe, productionPath), []);
  }
});

test("nested intent writes can change the outer stream variable", () => {
  const content = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, selected)
    Intent(Intent.ACTION_SEND).apply { selected = replacement }
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", selected)
  }`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(content.replace("selected =", "another ="), productionPath), []);
});

test("postfix operations on ClipData can replace the matching URI", () => {
  for (const assignment of ["clipData = VALUE", "setClipData(VALUE)"]) {
    for (const suffix of ["", ".let { other }", "\n  ?.also { change(it) }", ".takeIf { enabled }"]) {
      const content = `Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ${assignment.replace("VALUE", 'ClipData.newRawUri("PDF", uri)' + suffix)}
      }`;
      assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, suffix ? 1 : 0, content);
    }
  }
});

test("a continued flags expression is not a standalone read grant", () => {
  for (const suffix of ["", "\n    .and(0)", "\n    /* reset */ .inv()", "\n    and 0", "\n    and (0)"]) {
    const content = `Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      flags = Intent.FLAG_GRANT_READ_URI_PERMISSION${suffix}
      clipData = ClipData.newRawUri("PDF", uri)
    }`;
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, suffix ? 1 : 0, content);
  }
});

test("local declarations do not continue a flags or ClipData assignment", () => {
  const content = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    val title = name
    clipData = ClipData.newRawUri(title, uri)
    var count = 0
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath), []);
});

test("chained writes can invalidate direct share safeguards", () => {
  for (const change of ["setFlags(0)", "setClipData(null)", "putExtra(Intent.EXTRA_STREAM, other)"]) {
    const content = `Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", uri);
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .${change}
    }`;
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1, change);
    const independent = content.replace("addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)", "independent");
    assert.deepEqual(androidUriShareWithoutClipData.match(independent, productionPath), []);
  }
});

test("a deferred expression-bodied function cannot supply the grant", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  for (const prefix of ["fun deferred() = ", "fun deferred(): Intent =\n  "]) {
    const content = safe.replace("addFlags", prefix + "addFlags");
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
});

test("destructuring between URI captures can rebind their root", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, holder.uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", holder.uri)
  }`;
  const binding = "val (_, holder) = pair; ";
  const between = safe.replace("clipData", binding + "clipData");
  assert.equal(androidUriShareWithoutClipData.match(between, productionPath).length, 1);
  const before = safe.replace("putExtra", binding + "putExtra");
  assert.deepEqual(androidUriShareWithoutClipData.match(before, productionPath), []);
});

function appendToApply(source: string, statement: string): string {
  const block = source.trimEnd();
  assert.ok(block.endsWith("}"));
  return block.slice(0, -1) + statement + " }";
}

test("the labeled apply receiver owns its grants and later mutations", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    this@apply.putExtra(Intent.EXTRA_STREAM, uri)
    this@apply.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    this@apply.clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const plain = safe.replaceAll("this@apply.", "");
  for (const change of ["flags = 0", "clipData = null", "putExtra(Intent.EXTRA_STREAM, other)"]) {
    const changed = appendToApply(plain, "this@apply." + change);
    assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1, change);
  }
});

test("a label can change the URI before ClipData captures it", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, selected)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", selected)
  }`;
  const changed = safe.replace('"PDF"', 'run { selected = other; "PDF" }');
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
});

test("local callables cannot provide implicit Intent safeguards", () => {
  for (const name of ["addFlags", "setFlags", "setClipData"]) {
    const grant = name === "setFlags" ? "setFlags" : "addFlags";
    const safe = `fun share() {
      fun ${name}(value: Any) { consume(value) }
      Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_STREAM, uri)
        ${grant}(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setClipData(ClipData.newRawUri("PDF", uri))
      }
    }`;
    assert.equal(androidUriShareWithoutClipData.match(safe, productionPath).length, 1, name);
    for (const receiver of ["this", "this@apply"]) {
      const explicit = safe.replace("        " + name, "        " + receiver + "." + name);
      assert.deepEqual(androidUriShareWithoutClipData.match(explicit, productionPath), [], name);
    }
  }
});

test("destructured locals shadow only implicit Intent property writes", () => {
  const content = `fun share() {
    var (flags, clipData) = pair
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
      clipData = ClipData.newRawUri("PDF", uri)
    }
  }`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  const explicit = content.replace("flags =", "this.flags =").replace("clipData =", "this@apply.clipData =");
  assert.deepEqual(androidUriShareWithoutClipData.match(explicit, productionPath), []);
});

test("a later list of streams invalidates the earlier single URI", () => {
  for (const receiver of ["", "this.", "this@apply."]) {
    const content = `Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", uri);
      ${receiver}putParcelableArrayListExtra(Intent.EXTRA_STREAM, otherUris)
    }`;
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  }
});

test("a typed block function does not consume later assignments", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    fun title(): String { return name }
    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri(title(), uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
});

test("typed local bindings between captures can replace a URI or its root", () => {
  for (const [uri, declaration] of [["uri", "val uri: Uri = replacement"], ["holder.uri", "var holder: Holder = other"]]) {
    const safe = `Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, ${uri})
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", ${uri})
    }`;
    const between = safe.replace("clipData", declaration + "; clipData");
    assert.equal(androidUriShareWithoutClipData.match(between, productionPath).length, 1, declaration);
    const before = safe.replace("putExtra", declaration + "; putExtra");
    assert.deepEqual(androidUriShareWithoutClipData.match(before, productionPath), []);
  }
});

test("a local flag name does not prove an Android permission", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  for (const [name, value] of [
    ["FLAG_GRANT_READ_URI_PERMISSION", "0"],
    ["FLAG_ACTIVITY_NEW_TASK", "Intent.FLAG_GRANT_READ_URI_PERMISSION"],
  ]) {
    const local = "val " + name + " = " + value + "\n" + safe.replace("Intent." + name, name);
    assert.equal(androidUriShareWithoutClipData.match(local, productionPath).length, 1, name);
  }
  const removed = safe.replace("FLAG_ACTIVITY_NEW_TASK", "FLAG_GRANT_READ_URI_PERMISSION");
  assert.equal(androidUriShareWithoutClipData.match(removed, productionPath).length, 1);
});

test("a labeled receiver can update the enclosing URI between captures", () => {
  const safe = `class Share(var selected: Uri) {
    fun send() = Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("addFlags", "this@Share.selected = other; addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("a local call between captures may replace the selected URI", () => {
  const content = `fun share() {
    var selected = original
    fun change() { selected = other }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      change()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(content.replace("change()\n", ""), productionPath), []);
});

test("streams on a named or chained intent can precede its action", () => {
  for (const content of [
    "Intent().putExtra(Intent.EXTRA_STREAM, uri).setAction(Intent.ACTION_SEND)",
    "val outgoing = Intent(); outgoing.putExtra(Intent.EXTRA_STREAM, uri); outgoing.action = Intent.ACTION_SEND",
    "val outgoing: Intent = Intent(); outgoing.putExtra(Intent.EXTRA_STREAM, uri); outgoing.setAction(Intent.ACTION_SEND)",
  ]) {
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1, content);
  }
  const different = "val outgoing = Intent(); other.putExtra(Intent.EXTRA_STREAM, uri); outgoing.action = Intent.ACTION_SEND";
  assert.deepEqual(androidUriShareWithoutClipData.match(different, productionPath), []);
});

test("explicit invocation can change a captured URI", () => {
  const safe = `fun share() {
    var selected = original
    val change = { selected = other }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  for (const call of ["change()", "change.invoke()", "change?.invoke()"]) {
    const changed = safe.replace("addFlags", call + "; addFlags");
    assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1, call);
  }
});

test("a local block function can follow complete share assignments", () => {
  const content = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    fun first() { consume() }
    clipData = ClipData.newRawUri("PDF", uri)
    fun second() { consume() }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath), []);
});

test("receive-side action checks do not hide outgoing shares inside them", () => {
  for (const prefix of ["if (action == Intent.ACTION_SEND) {", "if (Intent.ACTION_SEND != action) {",
    "when (action) { Intent.ACTION_SEND -> {"]) {
    const receive = prefix + "\n  read(Intent.EXTRA_STREAM)\n";
    assert.deepEqual(androidUriShareWithoutClipData.match(receive + "}", productionPath), []);
    const outgoing = receive + "  Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri) }\n}";
    assert.deepEqual(androidUriShareWithoutClipData.match(outgoing, productionPath).map((m) => m.lineNumbers), [[3]]);
  }
});

test("a standalone share assignment can precede a qualified call", () => {
  const content = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri("PDF", uri)
    logger.record()
    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
    logger.record()
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath), []);
});

test("OR assignments add or preserve a known read grant", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
    flags = flags or Intent.FLAG_ACTIVITY_NEW_TASK
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  assert.equal(androidUriShareWithoutClipData.match(safe.replace("or Intent.FLAG_ACTIVITY_NEW_TASK", "and mask"), productionPath).length, 1);
});

test("a named intent can initialize its stream before assigning its action", () => {
  for (const init of ["Intent().putExtra(Intent.EXTRA_STREAM, uri)", "Intent().apply { putExtra(Intent.EXTRA_STREAM, uri) }"]) {
    const outgoing = "val outgoing = " + init + "\noutgoing.action = Intent.ACTION_SEND";
    assert.equal(androidUriShareWithoutClipData.match(outgoing, productionPath).length, 1);
  }
});

test("later writes to the same intent can add a stream or invalidate a safeguard", () => {
  const start = "val outgoing = Intent(Intent.ACTION_SEND).apply {";
  const safe = start + ' putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); ' +
    'clipData = ClipData.newRawUri("PDF", uri) }';
  for (const content of [start + " }.putExtra(Intent.EXTRA_STREAM, uri)",
    start + " }\noutgoing.putExtra(Intent.EXTRA_STREAM, uri)",
    safe + "\noutgoing.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)",
    safe + "\noutgoing.clipData = null"]) {
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1, content);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "\nother.clipData = null", productionPath), []);
});

test("a list of streams needs review even when ClipData is present", () => {
  const content = `Intent(Intent.ACTION_SEND_MULTIPLE).apply {
    putParcelableArrayListExtra(Intent.EXTRA_STREAM, list)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", first)
  }`;
  assert.match(androidUriShareWithoutClipData.match(content, productionPath)[0].matchedPattern, /without a proven/);
  assert.match(androidUriShareWithoutClipData.match(content.replace("addFlags", "ignore"), productionPath)[0].matchedPattern,
    /without FLAG_GRANT_READ_URI_PERMISSION/);
});

test("later writes outside parenthesized initializers and nested blocks remain visible", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  for (const [init, write] of [
    ["(" + safe + ")", "outgoing.setFlags(0)"],
    [safe, "run { consume() }; outgoing.setFlags(0)"],
    [safe, "fun nested() { consume() }; outgoing.setFlags(0)"],
    [safe, "++outgoing.flags"],
    [safe, "outgoing.flags--"],
  ]) {
    const content = "fun share() { val outgoing = " + init + "; " + write + " }";
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1, write);
  }
  const separate = "fun share() { val outgoing = " + safe + " }\nfun other() { outgoing.setFlags(0) }";
  assert.deepEqual(androidUriShareWithoutClipData.match(separate, productionPath), []);
});

test("qualified Intent declarations and scope functions still target the outgoing intent", () => {
  const safe = `val outgoing: android.content.Intent = android.content.Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  for (const change of ["setFlags(0)", "apply { flags = 0 }", "run { clipData = null }",
    "also { it.flags = 0 }", "let { target -> target.setFlags(0) }"]) {
    assert.equal(androidUriShareWithoutClipData.match(safe + "\noutgoing." + change, productionPath).length, 1, change);
    assert.deepEqual(androidUriShareWithoutClipData.match(safe + "\nother." + change, productionPath), []);
  }
  const added = "val outgoing = Intent(Intent.ACTION_SEND).apply { }\noutgoing.also { it.putExtra(Intent.EXTRA_STREAM, uri) }";
  assert.equal(androidUriShareWithoutClipData.match(added, productionPath).length, 1);
});

test("a list of incoming when labels is not an outgoing share", () => {
  const incoming = "when (action) { Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> read(Intent.EXTRA_STREAM) }";
  assert.deepEqual(androidUriShareWithoutClipData.match(incoming, productionPath), []);
  const outgoing = incoming.replace("read(Intent.EXTRA_STREAM)", "Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri) }");
  assert.equal(androidUriShareWithoutClipData.match(outgoing, productionPath).length, 1);
});

test("an inline non-local return can skip share safeguards", () => {
  const safe = `fun share(): Intent {
    return Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      fun title(): String { return name }
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const early = safe.replace("addFlags", "run { if (skip) return this }; addFlags");
  assert.equal(androidUriShareWithoutClipData.match(early, productionPath).length, 1);
});

test("implicit receiver assignments between captures can change a property URI", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, holder.uri)
    holder.apply { title = name }
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", holder.uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  for (const change of ["uri = other", "this.uri = other"]) {
    assert.equal(androidUriShareWithoutClipData.match(safe.replace("title = name", change), productionPath).length, 1);
  }
});

test("writes through aliases can invalidate the sharing receiver", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri);
  }`;
  for (const write of ["setFlags(0)", "clipData = null", "putExtra(Intent.EXTRA_STREAM, other)"]) {
    const inside = appendToApply(safe, "val copy = this; copy." + write);
    const after = safe + "\nval copy = outgoing; copy." + write;
    assert.equal(androidUriShareWithoutClipData.match(inside, productionPath).length, 1);
    assert.equal(androidUriShareWithoutClipData.match(after, productionPath).length, 1);
    assert.deepEqual(androidUriShareWithoutClipData.match(after.replace("= outgoing;", "= other;"), productionPath), []);
  }
});

test("writes through earlier aliases can change the captured URI", () => {
  const safe = `fun share(holder: Holder) {
    val alias = holder
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.uri)
    }
  }`;
  const changed = safe.replace("addFlags", "alias.uri = other; addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
});

test("nested intent masking preserves writes to an outer alias", () => {
  const content = `Intent(Intent.ACTION_SEND).apply {
    val outer = this
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
    Intent(Intent.ACTION_SEND).apply { outer.flags = 0 }
  }`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(content.replace("outer.flags", "this.flags"), productionPath), []);
});

test("later writes to an existing intent binding are tracked", () => {
  const safe = `var outgoing: Intent
  outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.equal(androidUriShareWithoutClipData.match(safe + "\noutgoing.setFlags(0)", productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "\nother.setFlags(0)", productionPath), []);
});

test("explicit and implicit accesses can change the same receiver property", () => {
  for (const [captured, target] of [["this.data", "data"], ["data", "this.data"]]) {
    const safe = `Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, ${captured})
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", ${captured})
    }`;
    const changed = safe.replace("addFlags", target + " = replacement; addFlags");
    assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1, target);
    assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  }
});

test("alias writes follow the receiver at the time of each assignment", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  var copy = other
  `;
  for (const [body, count] of [
    ["copy = outgoing; copy.setFlags(0); copy = other", 1],
    ["copy.setFlags(0); copy = outgoing", 0],
    ["copy = outgoing; copy = other; copy.setFlags(0)", 0],
  ] as const) {
    assert.equal(androidUriShareWithoutClipData.match(safe + body, productionPath).length, count, body);
  }
});

test("a callable parameter can shadow an implicit read grant", () => {
  const content = `fun share(addFlags: (Int) -> Unit) {
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", uri)
    }
  }`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(content.replace("addFlags(", "this.addFlags("), productionPath), []);
});

test("nullable aliases inside and after apply still refer to the outgoing intent", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri);
  }`;
  for (const content of [
    appendToApply(safe, "val copy: Intent? = this; copy?.setFlags(0)"),
    safe + "\nval copy: android.content.Intent? = outgoing; copy?.setFlags(0)",
  ]) {
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(
    safe + "\nvar copy: Intent? = outgoing; copy = null; copy?.setFlags(0)", productionPath), []);
});

test("outer aliases survive nested shadow declarations but follow actual reassignment", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  var copy = outgoing
  `;
  for (const [body, count] of [
    ["run { val copy = other; copy.setFlags(0) }", 0],
    ["run { val copy = other; use(copy) }; copy.setFlags(0)", 1],
    ["run { copy = other }; copy.setFlags(0)", 0],
    ["run { val outgoing = other; outgoing.setFlags(0) }", 0],
  ] as const) {
    assert.equal(androidUriShareWithoutClipData.match(safe + body, productionPath).length, count, body);
  }
});

test("conditional rebinding can leave the original receiver live", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  var copy = outgoing
  `;
  for (const statement of ["if (replace) copy = other", "if (replace) { copy = other }", "if (replace) run { copy = other }"]) {
    assert.equal(androidUriShareWithoutClipData.match(safe + statement + "; copy.setFlags(0)", productionPath).length, 1);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "copy = other; copy.setFlags(0)", productionPath), []);
});

test("reading a stream or writing it on an unrelated intent is not a share", () => {
  const start = "val outgoing = Intent(Intent.ACTION_SEND).apply { ";
  for (const action of ["read(Intent.EXTRA_STREAM)", "other.putExtra(Intent.EXTRA_STREAM, uri)",
    "removeExtra(Intent.EXTRA_STREAM)", "hasExtra(Intent.EXTRA_STREAM)"]) {
    assert.deepEqual(androidUriShareWithoutClipData.match(start + action + " }", productionPath), []);
  }
  const chained = start + "setType(mime).putExtra(Intent.EXTRA_STREAM, uri) }";
  assert.equal(androidUriShareWithoutClipData.match(chained, productionPath).length, 1);
  const alias = start + "val copy = this; copy.putExtra(Intent.EXTRA_STREAM, uri) }";
  assert.equal(androidUriShareWithoutClipData.match(alias, productionPath).length, 1);
});

test("the captured owner can itself be initialized from another binding", () => {
  const safe = `fun share(source: Holder) {
    val holder = source
    val alias = holder
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("addFlags", "alias.uri = other; addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("a local flags value cannot preserve a grant on this.flags", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    this.flags = flags or Intent.FLAG_ACTIVITY_NEW_TASK
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  assert.equal(androidUriShareWithoutClipData.match("val flags = 0\n" + safe, productionPath).length, 1);
});

test("qualified chains on an unrelated intent are not streams of the apply receiver", () => {
  const content = "Intent(Intent.ACTION_SEND).apply { other.setType(mime).putExtra(Intent.EXTRA_STREAM, uri) }";
  assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath), []);
  assert.equal(androidUriShareWithoutClipData.match(content.replace("other.", ""), productionPath).length, 1);
});

test("an uncalled local function does not mutate live intent aliases", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  var copy = outgoing
  `;
  const changed = safe + "fun unused() { copy = other }; copy.setFlags(0)";
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
  const unused = safe + "fun unused() { copy.setFlags(0) }";
  assert.deepEqual(androidUriShareWithoutClipData.match(unused, productionPath), []);
  assert.equal(androidUriShareWithoutClipData.match(unused + "; unused()", productionPath).length, 1);
});

test("deferred alias changes do not take effect at declaration time", () => {
  const content = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  var copy = ((outgoing))
  fun later() { copy = other }
  copy.setFlags(0)
  later()`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  assert.equal(androidUriShareWithoutClipData.match(content.replace("((outgoing))", "outgoing"), productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(content.replace("((outgoing))", "(other)"), productionPath), []);
  const inside = appendToApply(content.split("  var copy")[0], "val copy = (this); copy.setFlags(0)");
  assert.equal(androidUriShareWithoutClipData.match(inside, productionPath).length, 1);
});

test("qualified calls to an enclosing mutator can change the shared URI", () => {
  const safe = `class Share {
    var selected = original
    fun change() { selected = other }
    fun share() = Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("addFlags", "this@Share.change(); addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("try and catch assignments need not replace a live receiver", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  var copy = outgoing
  `;
  for (const body of ["try { read(); copy = other } catch (e: Exception) {}",
    "try { read() } catch (e: Exception) { copy = other }"]) {
    assert.equal(androidUriShareWithoutClipData.match(safe + body + "; copy.setFlags(0)", productionPath).length, 1);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "copy = other; copy.setFlags(0)", productionPath), []);
});

test("independent intent initializers with other actions own their extras", () => {
  for (const action of ["Intent.ACTION_VIEW", "Intent.ACTION_EDIT, uri", "context, Activity::class.java"]) {
    const nested = `Intent(Intent.ACTION_SEND).apply {
      Intent(${action}).apply { putExtra(Intent.EXTRA_STREAM, uri) }
    }`;
    assert.deepEqual(androidUriShareWithoutClipData.match(nested, productionPath), []);
  }
});

test("replacing the original variable preserves only aliases of its earlier value", () => {
  const safe = `var outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }
  val original = outgoing
  `;
  for (const replacement of ["other", "Intent()"]) {
    const changed = safe + "outgoing = " + replacement + "; ";
    assert.deepEqual(androidUriShareWithoutClipData.match(changed + "outgoing.setFlags(0)", productionPath), []);
    assert.equal(androidUriShareWithoutClipData.match(changed + "original.setFlags(0)", productionPath).length, 1);
  }
});

test("unused local functions cannot create an outgoing stream", () => {
  const start = "Intent(Intent.ACTION_SEND).apply { fun unused() { putExtra(Intent.EXTRA_STREAM, uri) }; ";
  assert.deepEqual(androidUriShareWithoutClipData.match(start + "}", productionPath), []);
  assert.equal(androidUriShareWithoutClipData.match(start + "unused() }", productionPath).length, 1);
});

test("nested intent bodies can bind both outer and inner aliases", () => {
  const content = `Intent(Intent.ACTION_SEND).apply {
    val outer = this
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
    Intent(Intent.ACTION_VIEW).apply {
      val copy = outer
      copy.setFlags(0)
    }
  }`;
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(content.replace("copy = outer", "copy = this"), productionPath), []);
});

test("named intents can receive a stream after another initializer", () => {
  const content = `val first = Intent(Intent.ACTION_SEND)
val second = Intent(Intent.ACTION_SEND)
first.putExtra(Intent.EXTRA_STREAM, uri)`;
  assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath).map((m) => m.lineNumbers), [[1]]);
});

test("nested two-argument constructors use their own share body", () => {
  for (const action of ["ACTION_SEND", "ACTION_SEND_MULTIPLE"]) {
    const content = `other.apply {
  Intent(Intent.${action}, uri).apply { putExtra(Intent.EXTRA_STREAM, uri) }
}`;
    assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath).map((m) => m.lineNumbers), [[2]]);
  }
});

test("an explicit trailing or continues the read flag expression", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
      Intent.FLAG_GRANT_READ_URI_PERMISSION
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
});

test("with blocks and intermediate calls retain their named receiver", () => {
  const safe = `val outgoing = Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }\n`;
  for (const change of ["with(outgoing) { flags = 0 }", "outgoing.setType(mime).setFlags(0)"]) {
    assert.equal(androidUriShareWithoutClipData.match(safe + change, productionPath).length, 1, change);
    assert.deepEqual(androidUriShareWithoutClipData.match(safe + change.replace("outgoing", "other"), productionPath), []);
  }
  const added = "val outgoing = Intent(Intent.ACTION_SEND).apply { }\nwith(outgoing) { putExtra(Intent.EXTRA_STREAM, uri) }";
  assert.equal(androidUriShareWithoutClipData.match(added, productionPath).length, 1);
});

test("class methods declared after a share can also change the URI", () => {
  const safe = `class Share {
    var selected = original
    fun share() = Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
    fun change() { selected = other }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("addFlags", "this@Share.change(); addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("fresh nested intent chains own their stream", () => {
  const nested = `Intent(Intent.ACTION_SEND).apply {
    Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(nested, productionPath).map((m) => m.lineNumbers), [[2]]);
});

test("nested call arguments preserve direct and named chain receivers", () => {
  const chain = "setType(resolver.getType(normalize(uri))).putExtra(Intent.EXTRA_STREAM, uri)";
  for (const [prefix, suffix] of [["Intent(Intent.ACTION_SEND).apply { ", " }"],
    ["val outgoing = Intent(Intent.ACTION_SEND).apply { }; outgoing.", ""]]) {
    const content = prefix + chain + suffix;
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1, content);
  }
  const other = "Intent(Intent.ACTION_SEND).apply { other." + chain + " }";
  assert.deepEqual(androidUriShareWithoutClipData.match(other, productionPath), []);
});

test("stream payloads in bulk extras belong to the receiving intent", () => {
  const match = (body: string) => androidUriShareWithoutClipData.match(
    "Intent(Intent.ACTION_SEND).apply { " + body + " }", productionPath,
  );
  for (const method of ["putExtras", "replaceExtras"]) {
    const bulk = method + "(Bundle().apply { putParcelable(Intent.EXTRA_STREAM, uri) })";
    assert.equal(match(bulk).length, 1);
    assert.equal(match(method + "(Bundle().apply { putParcelable((Intent.EXTRA_STREAM), uri) })").length, 1);
    assert.equal(match(method + "(bundleOf(((Intent.EXTRA_STREAM)) to uri))").length, 1);
    assert.equal(match(method + "(bundleOf(run { Intent.EXTRA_STREAM to uri }))").length, 1);
    assert.deepEqual(match(method + "(Bundle().apply { val unused = Intent.EXTRA_STREAM to uri })"), []);
    assert.deepEqual(match(method + "(Bundle().apply { val unused = Intent.EXTRA_STREAM to uri\nputString(Intent.EXTRA_TEXT, text) })"), []);
    const continued = "(Intent.EXTRA_STREAM to uri)\n.also { putParcelable(it.first, it.second) }";
    assert.equal(match(method + "(Bundle().apply { val unused = " + continued + " })").length, 1);
    const sideEffect = "(Intent.EXTRA_STREAM to uri).also { putParcelable(it.first, it.second) }";
    assert.equal(match(method + "(Bundle().apply { val unused = " + sideEffect + " })").length, 1);
    assert.deepEqual(match(method + "(bundleOf(run { val unused = Intent.EXTRA_STREAM to uri; Intent.EXTRA_TEXT to text }))"), []);
    assert.equal(match(method + "(run { val entry = Intent.EXTRA_STREAM to uri; bundleOf(entry) })").length, 1);
    assert.equal(match(method + "(bundleOf(run { val file = uri; (Intent.EXTRA_STREAM) to file }))").length, 1);
    assert.equal(match(method + "(Bundle().apply { this[(Intent.EXTRA_STREAM)] = uri })").length, 1);
    assert.deepEqual(match(method + "(Bundle().apply { putString(Intent.EXTRA_TEXT, (Intent.EXTRA_STREAM)) })"), []);
    assert.deepEqual(match(method + "(bundleOf(otherKey(Intent.EXTRA_STREAM) to uri))"), []);
    assert.equal(match(method + "(bundleOf(Intent.EXTRA_STREAM to uri))").length, 1);
    assert.equal(match(method + "(Bundle().apply { this[Intent.EXTRA_STREAM] = uri })").length, 1);
    assert.equal(match("this@apply." + bulk).length, 1);
    assert.deepEqual(match("other." + bulk), []);
    assert.equal(match("val alias = this; alias." + bulk).length, 1);
    const later = "val send = Intent(Intent.ACTION_SEND).apply {}; send." + bulk;
    assert.equal(androidUriShareWithoutClipData.match(later, productionPath).length, 1);
    assert.deepEqual(match(method + "(Bundle().apply { putString(Intent.EXTRA_TEXT, text) })"), []);
    assert.deepEqual(match(method + "(Bundle().apply { putString(Intent.EXTRA_TEXT, Intent.EXTRA_STREAM) })"), []);
    assert.deepEqual(match(method + "(bundle); other.putExtra(Intent.EXTRA_STREAM, uri)"), []);
  }
});

test("initialization before a read-only local call does not change URI identity", () => {
  const safe = `fun share() {
    var selected = original
    fun observe() { print(selected) }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      observe()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const nested = safe.replace("print(selected)", "fun unused() { selected = replacement }; print(selected)");
  assert.deepEqual(androidUriShareWithoutClipData.match(nested, productionPath), []);
  const called = nested.replace("print(selected)", "unused()");
  assert.equal(androidUriShareWithoutClipData.match(called, productionPath).length, 1);
  const changed = safe.replace("print(selected)", "selected = replacement");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("called functions and lambdas can mutate a captured object through an alias", () => {
  for (const declaration of ["fun update()", "val update ="]) {
    const safe = `fun share(holder: Holder) {
      val alias = holder
      ${declaration} { print(alias.uri) }
      Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_STREAM, holder.uri)
        update()
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("PDF", holder.uri)
      }
    }`;
    assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
    const changed = safe.replace("print(alias.uri)", "alias.uri = replacement");
    assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1, declaration);
  }
});

test("unused local writes between URI captures do not change the value", () => {
  const safe = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, selected)
    fun unused() { selected = replacement }
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", selected)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("addFlags", "unused(); addFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("typed callbacks between URI captures have the same effects as inferred callbacks", () => {
  const safe = `fun share() {
    var selected = original
    val change: () -> Unit = { print(selected) }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      change()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("print(selected)", "selected = replacement");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("aliases can name an intermediate part of a captured property path", () => {
  const safe = `fun share(holder: Holder) {
    val item = holder.item
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.item.uri)
      item.title = name
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.item.uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("item.title", "item.uri");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("a longer identifier is not a reference to a local function", () => {
  const start = "Intent(Intent.ACTION_SEND).apply { fun attach() { putExtra(Intent.EXTRA_STREAM, uri) }; ";
  assert.deepEqual(androidUriShareWithoutClipData.match(start + "attachTitle() }", productionPath), []);
  assert.equal(androidUriShareWithoutClipData.match(start + "attach() }", productionPath).length, 1);
});

test("aliases assigned in apply can escape its scope", () => {
  const safe = `lateinit var copy: Intent
  Intent(Intent.ACTION_SEND).apply {
    copy = this
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.equal(androidUriShareWithoutClipData.match(safe + "\ncopy.setFlags(0)", productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "\nother.setFlags(0)", productionPath), []);
  const added = "lateinit var copy: Intent; Intent(Intent.ACTION_SEND).apply { copy = this }; copy.putExtra(Intent.EXTRA_STREAM, uri)";
  assert.equal(androidUriShareWithoutClipData.match(added, productionPath).length, 1);
});

test("indirect local URI changes are checked without following cycles forever", () => {
  const safe = `fun share() {
    var selected = original
    fun update() { print(selected) }
    fun change() { update() }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      change()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("print(selected)", "selected = replacement");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
  const cyclic = safe.replace("print(selected)", "if (repeat) update()");
  assert.deepEqual(androidUriShareWithoutClipData.match(cyclic, productionPath), []);
});

test("multiline expression bodies retain their full mutation block", () => {
  const safe = `fun share() {
    var selected = original
    fun update() = run {
      print(selected)
    }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, selected)
      update()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", selected)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("print(selected)", "selected = replacement");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("a local mutation uses aliases at invocation time", () => {
  const safe = `fun share(holder: Holder, other: Holder) {
    var alias = other
    fun change() { alias.uri = replacement }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.uri)
      change()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("      change()", "      alias = holder; change()");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(changed.replace("alias = holder;", "alias = holder; alias = other;"), productionPath), []);
});

test("call arguments identify the object mutated by a parameter write", () => {
  const safe = `fun share(holder: Holder, other: Holder) {
    fun update(target: Holder) { print(target.uri) }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.uri)
      update(holder)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("print(target.uri)", "target.uri = replacement");
  for (const arg of ["holder", "target = holder", "lookup()"]) {
    assert.equal(androidUriShareWithoutClipData.match(changed.replace("update(holder)", "update(" + arg + ")"), productionPath).length, 1);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(changed.replace("update(holder)", "update(other)"), productionPath), []);
});

test("two calls of the same helper can use different URI owners", () => {
  const safe = `fun share(holder: Holder, other: Holder) {
    fun update(target: Holder) { print(target.uri) }
    fun change() { update(other); update(holder) }
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.uri)
      change()
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("print(target.uri)", "target.uri = replacement");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("an escaped receiver can be modified after an enclosing run block", () => {
  const safe = `fun share() {
    lateinit var copy: Intent
    run {
      Intent(Intent.ACTION_SEND).apply {
        copy = this
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("PDF", uri)
      }
    }
  `;
  assert.equal(androidUriShareWithoutClipData.match(safe + "copy.setFlags(0) }", productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "copy = other; copy.setFlags(0) }", productionPath), []);
  assert.deepEqual(androidUriShareWithoutClipData.match(safe + "run { val copy = other; copy.setFlags(0) } }", productionPath), []);
});

test("aliases local to run do not escape into an unrelated outer variable", () => {
  const safe = `fun share() {
    val copy = other
    run {
      lateinit var copy: Intent
      Intent(Intent.ACTION_SEND).apply {
        copy = this
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("PDF", uri)
      }
    }
    copy.setFlags(0)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("    }\n    copy.setFlags", "      copy.setFlags(0)\n    }\n    copy.setFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("repeated read-only helper calls share analysis without hiding a different owner", () => {
  const helpers = Array.from({ length: 14 }, (_, i) =>
    `fun step${i + 1}(target: Holder) { step${i}(target); step${i}(target) }`).join("\n");
  const safe = `fun share(holder: Holder, other: Holder) {
    fun step0(target: Holder) { print(target.uri) }
    ${helpers}
    Intent(Intent.ACTION_SEND).apply {
      putExtra(Intent.EXTRA_STREAM, holder.uri)
      step14(other)
      step14(holder)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", holder.uri)
    }
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("print(target.uri)", "target.uri = replacement");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
});

test("another alias can carry a local receiver out of run", () => {
  const safe = `fun share() {
    lateinit var escaped: Intent
    val copy = other
    run {
      lateinit var copy: Intent
      Intent(Intent.ACTION_SEND).apply {
        copy = this
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("PDF", uri)
      }
      escaped = copy
    }
    copy.setFlags(0)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  const changed = safe.replace("copy.setFlags", "escaped.setFlags");
  assert.equal(androidUriShareWithoutClipData.match(changed, productionPath).length, 1);
  const reassigned = changed.replace("escaped.setFlags", "escaped = other; escaped.setFlags");
  assert.deepEqual(androidUriShareWithoutClipData.match(reassigned, productionPath), []);
});

test("only the Intent returned by run receives subsequent writes", () => {
  const share = `Intent(Intent.ACTION_SEND).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  const count = (body: string) => androidUriShareWithoutClipData.match("fun share() { " + body + " }", productionPath).length;
  assert.equal(count(`val result = run { prepare(); ${share} }; result.setFlags(0)`), 1);
  assert.equal(count(`var result: Intent = run { ${share}; other }; result.setFlags(0)`), 0);
  assert.equal(count(`run { ${share} }.setFlags(0)`), 1);
  assert.equal(count(`run { ${share} }\n    .addFlags(extra).setFlags(0)`), 1);
  assert.equal(count(`run { ${share}; other }.setFlags(0)`), 0);
  assert.equal(count(`val result = run { val local = ${share}; local }; result.setFlags(0)`), 1);
  assert.equal(count(`val result = run { ${share}; ; }; result.setFlags(0)`), 1);
  assert.equal(count(`val result = run { val local = ${share}; local;\n; }; result.setFlags(0)`), 1);
  assert.equal(count(`val result = run { ${share} }; startActivity(result)`), 0);
  assert.equal(count(`val result = run { (\n${share}\n) }; result.setFlags(0)`), 1);
  assert.equal(count(`val result = run { otherIntent(${share}) }; result.setFlags(0)`), 0);
  assert.equal(count(`val result = run { otherIntent(\n${share}\n) }; result.setFlags(0)`), 0);
  assert.equal(count(`val result = run { val local = ${share}; otherIntent(\nlocal\n) }; result.setFlags(0)`), 0);
});

test("stream before an assigned action is inside the same apply block", () => {
  const content = 'Intent().apply { putExtra(Intent.EXTRA_STREAM, uri); action = Intent.ACTION_SEND }';
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
});

test("assigned Intent actions require a known and unmodified sharing receiver", () => {
  const safe = `Intent().apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    action = Intent.ACTION_SEND
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipData = ClipData.newRawUri("PDF", uri)
  }`;
  assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
  for (const content of [safe.replace("Intent()", "unknown"), safe + ".setFlags(0)"]) {
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath)[0]?.matchedPattern,
      "EXTRA_STREAM content URI share without a proven unconditional read grant and ClipData assignment");
  }
});

test("wtf and println flag sensitive arguments only", () => {
  for (const prefix of ["Log.wtf(TAG,", "android.util.Log.println(Log.ERROR, TAG,"]) {
    assert.equal(sensitiveAndroidLog.match(prefix + " password)", productionPath).length, 1);
    assert.deepEqual(sensitiveAndroidLog.match(prefix + ' "ready")', productionPath), []);
  }
});

test("standalone extra reads and deletions are not lost to prefilters", () => {
  assert.equal(androidIntentInputSurface.match('getIntent().getStringExtra("name")', productionPath).length, 1);
  assert.equal(androidIntentInputSurface.match('intent.getIntArrayExtra("ids")', productionPath).length, 1);
  assert.equal(androidIntentInputSurface.match('intent.getParcelableArrayExtra(Intent.EXTRA_STREAM)', productionPath).length, 1);
  assert.equal(androidIntentInputSurface.match('intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)', productionPath).length, 1);
  assert.equal(androidIntentInputSurface.match('intent.getParcelableExtra<Envelope<Uri>>(Intent.EXTRA_STREAM)', productionPath).length, 1);
  assert.equal(knitToolsFileUriSurface.match("file.deleteRecursively()", productionPath).length, 1);
});

test("XML attributes accept either paired quote style", () => {
  for (const quote of ['"', "'"]) {
    assert.equal(androidExportedComponent.match(
      "<activity android:exported=" + quote + "true" + quote + " />",
      "app/src/main/AndroidManifest.xml").length, 1);
    assert.equal(fileproviderBroadPath.match(
      "<files-path path=" + quote + "." + quote + " />",
      "app/src/main/res/xml/file_paths.xml").length, 1);
  }
});

test("transcripts and direct Ravelry credentials remain review candidates", () => {
  assert.equal(sensitiveAndroidLog.match("Log.d(TAG, transcript)", productionPath).length, 1);
  for (const name of ["CLIENT_SECRET", "ACCESS_TOKEN", "REFRESH_TOKEN", "OAUTH2_SYNTHETIC"]) {
    assert.equal(ravelryCredentialSurface.match("val value = BuildConfig.RAVELRY_" + name, productionPath).length, 1);
  }
  assert.equal(ravelryCredentialSurface.match(
    'buildConfigField("String", "RAVELRY_CLIENT_SECRET", configuredValue)',
    "app/build.gradle.kts").length, 1);
});

test("stream grants must apply to the sharing intent and remain enabled", () => {
  const beginning = "Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri); ";
  for (const body of [
    'other.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); other.clipData = ClipData.newRawUri("label", uri)',
    'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); clipData = ClipData.newRawUri("label", uri); removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)',
    'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); clipData = ClipData.newRawUri("label", uri); if (condition) { removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }',
    'if (condition) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); clipData = ClipData.newRawUri("label", uri)',
    'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); if (condition) clipData = ClipData.newRawUri("label", uri)',
    'val flagsForLater = Intent.FLAG_GRANT_READ_URI_PERMISSION; clipData = ClipData.newRawUri("label", uri)',
  ]) {
    assert.equal(androidUriShareWithoutClipData.match(beginning + body + " }", productionPath).length, 1, body);
  }
  assert.equal(androidUriShareWithoutClipData.match(
    beginning + '}\nother.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); other.clipData = ClipData.newRawUri("label", uri)',
    productionPath).length, 1);
});

test("nested Kotlin comments do not contribute share-grant tokens", () => {
  const nested = '/* start /* nested */ addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) */';
  const content = 'Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri); ' +
    nested + '; clipData = ClipData.newRawUri("label", uri) }';
  assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
});

test("ClipData must contain the same URI as EXTRA_STREAM", () => {
  for (const assignment of [
    "clipData = null",
    'clipData = ClipData.newPlainText("label", text)',
    'clipData = ClipData.newRawUri("label", otherUri)',
    'clipData = ClipData.newRawUri("label", uri); clipData = null',
  ]) {
    const content = 'Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri); ' +
      'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); ' + assignment + " }";
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1, assignment);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(
    'Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri); ' +
    'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); clipData = ClipData.newUri(resolver, "label", uri) }',
    productionPath), []);
});

test("share checks the final stream and an unconditional read-grant expression", () => {
  const start = "Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, firstUri); ";
  const grant = "addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); ";
  const clip = 'clipData = ClipData.newRawUri("label", firstUri); ';
  for (const body of [
    grant + clip + "putExtra(Intent.EXTRA_STREAM, secondUri)",
    grant + clip + "this.flags = 0",
    grant + clip + "this.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)",
    grant + clip + "this.clipData = null",
    grant + clip + "this.setClipData(null)",
    grant + clip + "setClipData(null)",
    grant + clip + "run { setClipData(null) }",
    grant + clip + "this.flags -= 1",
    grant + clip + "flags++",
    grant + clip + "--flags",
    grant + clip + "run { flags *= 0 }",
    "val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION; " + clip,
    grant + "var " + clip,
    grant + "firstUri = secondUri; " + clip,
    grant + clip + "setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION.inv())",
    clip + "flags = flags and Intent.FLAG_GRANT_READ_URI_PERMISSION.inv()",
  ]) {
    assert.equal(androidUriShareWithoutClipData.match(start + body + " }", productionPath).length, 1, body);
  }
  assert.deepEqual(androidUriShareWithoutClipData.match(start + grant + clip + " }", productionPath), []);
  assert.deepEqual(androidUriShareWithoutClipData.match(start + "this." + grant + "this." + clip + " }", productionPath), []);
});

test("share scan retains executable Kotlin templates and skips their literal text", () => {
  const expression = 'val rendered = "${Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri) }}"';
  const text = 'val rendered = "Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uri) }"';
  assert.equal(androidUriShareWithoutClipData.match(expression, productionPath).length, 1);
  assert.deepEqual(androidUriShareWithoutClipData.match(text, productionPath), []);
});

test("file provider paths normalize XML-encoded path characters", () => {
  const path = "app/src/main/res/xml/file_paths.xml";
  assert.equal(fileproviderBroadPath.match('<files-path path="&#46;&#x2f;" />', path).length, 1);
  assert.deepEqual(fileproviderBroadPath.match('<files-path path="exports&#x2f;" />', path), []);
});

for (const [base, label] of [
  ["AppCompatActivity", "Android activity entry point"],
  ["GlanceAppWidgetReceiver", "Glance app widget receiver entry point"],
  ["BroadcastReceiver", "Android broadcast receiver entry point"],
  ["LifecycleService", "Android service entry point"],
  ["CoroutineWorker", "WorkManager background execution entry point"],
]) {
  test("long constructor preserves the " + base + " entry point", () => {
    const parameters = Array.from({ length: 40 }, (_, index) => "val argument" + index + ": String").join(", ");
    const content = "class Entry(" + parameters + ") : " + base + "() {}";
    assert.deepEqual(androidKotlinEntrypointSurface.match(content, productionPath)
      .map(match => match.matchedPattern), [label]);
    if (base === "BroadcastReceiver") {
      assert.equal(widgetMutationSurface.match(content, productionPath).length, 1);
    }
  });
  test(`class boundaries preserve names and lines for ${base}`, () => {
    const content = [
      "class Helper {}",
      `class First : ${base}() {}`,
      "class BodylessHelper",
      "class Second(",
      "  value: String,",
      `) : android.example.${base}() {}`,
    ].join("\n");
    const matches = androidKotlinEntrypointSurface.match(content, productionPath);
    assert.deepEqual(matches.map((match) => match.matchedPattern), [label, label]);
    assert.deepEqual(matches.map((match) => match.lineNumbers), [[2], [4]]);
    assert.deepEqual(matches.map((match) =>
      content.split("\n")[match.lineNumbers[0] - 1].match(/class (\w+)/)?.[1]),
    ["First", "Second"]);
    if (base === "BroadcastReceiver") {
      assert.deepEqual(widgetMutationSurface.match(content, productionPath)
        .map((match) => match.lineNumbers), [[2], [4]]);
    }
  });
  test(`constructor lambda defaults preserve the ${base} entry point`, () => {
    const content = `class Helper {}\nclass Entry(val hook: () -> Unit = { run { } }) : ${base}() {}`;
    assert.deepEqual(androidKotlinEntrypointSurface.match(content, productionPath)
      .map((match) => [match.matchedPattern, match.lineNumbers]), [[label, [2]]]);
    if (base === "BroadcastReceiver") {
      assert.deepEqual(widgetMutationSurface.match(content, productionPath)
        .map((match) => match.lineNumbers), [[2]]);
    }
  });
  test(`modified constructors preserve the ${base} entry point`, () => {
    const content = `class Entry\n internal constructor(val hook: () -> Unit = { run { } }) : ${base}() {}`;
    assert.deepEqual(androidKotlinEntrypointSurface.match(content, productionPath)
      .map((match) => [match.matchedPattern, match.lineNumbers]), [[label, [1]]]);
  });
  test(`function type bounds preserve the ${base} entry point`, () => {
    const content = `class Helper {}\nabstract class Entry<T : () -> Unit> : ${base}()`;
    assert.deepEqual(androidKotlinEntrypointSurface.match(content, productionPath)
      .map((match) => [match.matchedPattern, match.lineNumbers]), [[label, [2]]]);
    if (base === "BroadcastReceiver") {
      assert.deepEqual(widgetMutationSurface.match(content, productionPath)
        .map((match) => match.lineNumbers), [[2]]);
    }
  });
}

test("widget receiver matching cannot start in a previous class", () => {
  const content = "class Helper {}\r\nclass Receiver\r\n : BroadcastReceiver() {}";
  const matches = widgetMutationSurface.match(content, productionPath);
  assert.deepEqual(matches.map((match) => match.lineNumbers), [[2]]);
  assert.ok(matches[0].snippet.includes("class Receiver"));
});

test("constructor defaults still expose WorkManager scheduling", () => {
  const content = "class Scheduler(val manager: WorkManager = WorkManager.getInstance(context)) {}";
  assert.deepEqual(androidKotlinEntrypointSurface.match(content, productionPath)
    .map((match) => match.matchedPattern), ["WorkManager scheduling surface"]);
});

for (const action of ["ACTION_SEND", "ACTION_SEND_MULTIPLE"]) {
  test(`${action} cannot borrow grants from comments or strings`, () => {
    for (const decoy of [
      "// FLAG_GRANT_READ_URI_PERMISSION clipData",
      'val hint = "FLAG_GRANT_READ_URI_PERMISSION ClipData.newRawUri"',
    ]) {
      const content = `fun share(uri: Uri) = Intent(Intent.${action}).apply {
  putExtra(Intent.EXTRA_STREAM, uri)
  ${decoy}
}`;
      assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath)
        .map((match) => match.lineNumbers), [[1]]);
    }
  });
  test(`${action} ignores decoy actions and streams in comments and strings`, () => {
    const safe = `fun share(uri: Uri) = Intent(Intent.${action}).apply {
  putExtra(Intent.EXTRA_STREAM, uri)
  // Intent.${action} is not another share boundary
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  clipData = ClipData.newRawUri("PDF", uri)
}`;
    assert.deepEqual(androidUriShareWithoutClipData.match(safe, productionPath), []);
    for (const decoy of [
      `// Intent.${action} Intent.EXTRA_STREAM`,
      `val text = "Intent.${action} Intent.EXTRA_STREAM"`,
      `Intent(Intent.${action}).apply { /* Intent.EXTRA_STREAM */ }`,
    ]) {
      assert.deepEqual(androidUriShareWithoutClipData.match(decoy, productionPath), []);
    }
  });
  test(`${action} keeps nested local functions inside the share boundary`, () => {
    for (const grants of ["", "addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)",
      'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); clipData = ClipData.newRawUri("PDF", uri)']) {
      const content = `fun share(uri: Uri) = Intent(Intent.${action}).apply {
  fun title(): String {
    fun label() = "Pattern"
    return label()
  }
  putExtra(Intent.EXTRA_TITLE, title())
  putExtra(Intent.EXTRA_STREAM, uri)
  ${grants}
}
private fun later() {
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  clipData = ClipData.newRawUri("synthetic", uri)
}`;
      const matches = androidUriShareWithoutClipData.match(content, productionPath);
      assert.deepEqual(matches.map((match) => match.lineNumbers),
        grants.includes("clipData") ? [] : [[1]]);
      if (matches.length > 0) {
        assert.equal(matches[0].matchedPattern, grants.includes("FLAG_GRANT")
          ? "EXTRA_STREAM content URI share without ClipData"
          : "EXTRA_STREAM content URI share without FLAG_GRANT_READ_URI_PERMISSION");
      }
    }
  });
  test(`${action} ignores fun inside strings and comments at the function boundary`, () => {
    const content = `fun share(uri: Uri) = Intent(Intent.${action}).apply {
  putExtra(Intent.EXTRA_TITLE, "A fun pattern")
  // fun is a keyword, not a declaration here
  putExtra(Intent.EXTRA_STREAM, uri)
}
private fun later() {
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  clipData = ClipData.newRawUri("synthetic", uri)
}`;
    assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath)
      .map((match) => match.lineNumbers), [[1]]);
  });
  for (const grants of ["", "addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)",
    'clipData = ClipData.newRawUri("synthetic", uri)']) {
    test(`${action} cannot borrow later function permissions: ${grants || "neither"}`, () => {
      const content = `fun share(uri: Uri) = Intent(Intent.${action}).apply {
  putExtra(Intent.EXTRA_STREAM, uri)
  ${grants}
}
private suspend fun later(uri: Uri) {
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  clipData = ClipData.newRawUri("synthetic", uri)
}`;
      const matches = androidUriShareWithoutClipData.match(content, productionPath);
      assert.deepEqual(matches.map((match) => match.lineNumbers), [[1]]);
      assert.equal(matches[0].matchedPattern, grants.includes("FLAG_GRANT")
        ? "EXTRA_STREAM content URI share without ClipData"
        : "EXTRA_STREAM content URI share without FLAG_GRANT_READ_URI_PERMISSION");
    });
  }
  test(`${action} with both permissions is safe`, () => {
    const content = `fun share(uri: Uri) = Intent(Intent.${action}).apply {
  putExtra(Intent.EXTRA_STREAM, uri)
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  clipData = ClipData.newRawUri("synthetic", uri)
}`;
    assert.deepEqual(androidUriShareWithoutClipData.match(content, productionPath), []);
  });
  test(`${action} retains chained mutations and early exits from nested blocks`, () => {
    const intent = `Intent(Intent.${action}).apply {
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      clipData = ClipData.newRawUri("PDF", uri)
    }`;
    assert.deepEqual(androidUriShareWithoutClipData.match("(" + intent + ")", productionPath), []);
    for (const unsafe of [
      intent + ".setFlags(0)",
      "(" + intent + ").setFlags(0)",
      "((" + intent + "))\n  .setFlags(0)",
      intent + "\n  .apply { clipData = null }",
      intent.replace("addFlags", "run { if (skip) return@apply }; addFlags"),
    ]) {
      assert.equal(androidUriShareWithoutClipData.match(unsafe, productionPath).length, 1);
    }
  });
  test(`${action} keeps a review candidate when a nested block changes the shared URI`, () => {
    const content = `fun share(original: Uri, replacement: Uri): Intent {
  var selected = original
  return Intent(Intent.${action}).apply {
    putExtra(Intent.EXTRA_STREAM, selected)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    run { selected = replacement }
    clipData = ClipData.newRawUri("PDF", selected)
  }
}`;
    assert.equal(androidUriShareWithoutClipData.match(content, productionPath).length, 1);
  });
}

test("ACTION_SENDTO and longer identifiers are not stream share actions", () => {
  for (const action of ["ACTION_SENDTO", "ACTION_SENDER", "ACTION_SEND_MULTIPLE_EXTRA"]) {
    assert.deepEqual(androidUriShareWithoutClipData.match(
      `Intent(Intent.${action}).putExtra(Intent.EXTRA_STREAM, uri)`, productionPath), []);
  }
});

for (const expression of [
  'format(normalize(value)) + syntheticToken',
  '")" + syntheticToken',
  String.raw`"escaped quote: \" )" + syntheticToken`,
  String.raw`"escaped slash: \\" + syntheticToken`,
  `'(' + format(value) + syntheticToken`,
  '"""raw ) ( " text""" + syntheticToken',
  '"text: ${normalize(")")}" + syntheticToken',
  '"""raw: ${normalize(")") }""" + syntheticToken',
]) {
  test(`sensitive argument survives log call boundaries: ${expression}`, () => {
    const content = `android.util.Log.d(TAG, ${expression})`;
    assert.deepEqual(sensitiveAndroidLog.match(content, productionPath)
      .map((match) => match.lineNumbers), [[1]]);
  });
}

test("safe logs end before a later sensitive identifier despite strings and escapes", () => {
  const content = String.raw`Log.d(TAG, format(normalize(value)) + "( \" )" + '(' + "\\")
val syntheticToken = "synthetic-only"
Log.i(TAG, """raw ( ) " text""")`;
  assert.deepEqual(sensitiveAndroidLog.match(content, productionPath), []);
});

for (const comment of [
  "/* don't extend the call */",
  "/* outer /* nested */ don't extend the call */",
  "// don't extend the call\n",
]) {
  test(`safe log boundaries ignore comment apostrophes: ${comment}`, () => {
    const content = `Log.d(TAG, ${comment} "ready")\nval password = "synthetic-only"`;
    assert.deepEqual(sensitiveAndroidLog.match(content, productionPath), []);
  });
}

test("FirebaseAuth identifiers pass the callable boundary pre-filter", () => {
  const matches = ravelryFirebaseCallableSurface.match(
    "val auth = FirebaseAuth.getInstance()",
    productionPath,
  );
  assert.deepEqual(matches.map((match) => match.matchedPattern), ["Firebase Auth boundary"]);
});

test("flags Android Kotlin entry points without scanning test files", () => {
  const content = `
class MainActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) = Unit
}

class CounterWidgetActions : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) = Unit
}`;

  const matches = androidKotlinEntrypointSurface.match(
    content,
    "app/src/main/java/com/finnvek/knittools/MainActivity.kt",
  );
  const testMatches = androidKotlinEntrypointSurface.match(
    content,
    "app/src/test/java/com/finnvek/knittools/MainActivityTest.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern).sort(),
    ["Android activity entry point", "Android broadcast receiver entry point"],
  );
  assert.deepEqual(testMatches, []);
});

test("flags intent extras and callback data reads", () => {
  const content = `
private fun handle(intent: Intent?) {
  val uri = intent?.data
  val text = intent?.getStringExtra(Intent.EXTRA_TEXT)
  val projectId = intent?.getLongExtra(EXTRA_PROJECT_ID, 0L)
}`;

  const matches = androidIntentInputSurface.match(
    content,
    "app/src/main/java/com/finnvek/knittools/MainActivity.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern).sort(),
    ["Android intent data URI read", "Android intent extra read", "Android text share extra read"],
  );
});

test("flags FileProvider, SAF, and content resolver file boundaries", () => {
  const content = `
fun copy(context: Context, uri: Uri) {
  context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
  context.contentResolver.openInputStream(uri)?.use { input -> input.copyTo(output) }
  AppFileStorage.openReadDescriptor(context, uri)
  FileProvider.getUriForFile(context, authority, file)
}`;

  const matches = knitToolsFileUriSurface.match(
    content,
    "app/src/main/java/com/finnvek/knittools/data/storage/AppFileStorage.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern).sort(),
    [
      "Android FileProvider URI creation",
      "Android content resolver file read",
      "Android persistable URI permission boundary",
      "File copy boundary",
      "ParcelFileDescriptor URI read boundary",
    ],
  );
});

test("flags Firebase callable and auth boundaries for the Ravelry backend", () => {
  const content = `
class RavelryBackendClient(
  private val functions: FirebaseFunctions,
) {
  suspend fun import(url: String) {
    Firebase.auth.signInAnonymously()
    functions.getHttpsCallable("ravelryImportPatternByUrl").call(mapOf("url" to url))
  }
}`;

  const matches = ravelryFirebaseCallableSurface.match(
    content,
    "app/src/main/java/com/finnvek/knittools/data/remote/RavelryBackendClient.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern).sort(),
    ["Firebase Auth boundary", "Firebase callable function boundary", "Ravelry backend callable name"],
  );
});

test("widget boundaries do not require unrelated standalone widget text", () => {
  const cases = [
    ["fun persist() { CounterWidgetState.save(context, data) }", "Widget persisted state boundary"],
    ["fun persist() { updateAppWidgetState(context, definition, id) {} }", "Glance widget persisted state write"],
    ["fun persist() { preferences.updatePreferencesSafely(\"state\") {} }", "Widget persisted DataStore write"],
    ["fun launch() { issueLaunchId(context) }", "Widget launch-token trust boundary"],
    ["fun launch() { consumeLaunchId(context, id) }", "Widget launch-token trust boundary"],
  ];
  for (const [content, expected] of cases) {
    assert.deepEqual(
      widgetMutationSurface.match(content, "app/src/main/java/com/finnvek/knittools/widget/CounterWidgetState.kt")
        .map(match => match.matchedPattern),
      [expected],
      content,
    );
  }
});

test("flags widget launch-token and persisted state write boundaries", () => {
  const tokenContent = `
object CounterLaunchTokenStore {
  internal fun consumeLaunchId(context: Context, launchId: String?): Boolean = false
}`;
  const tokenMatches = widgetMutationSurface.match(
    tokenContent,
    "app/src/main/java/com/finnvek/knittools/data/storage/CounterLaunchTokenStore.kt",
  );

  const stateContent = `
suspend fun persist(context: Context, data: WidgetData, glanceId: GlanceId) {
  CounterWidgetState.save(context, data)
  context.widgetDataStore.updatePreferencesSafely("Widget state") {}
  updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) {}
}`;
  const stateMatches = widgetMutationSurface.match(
    stateContent,
    "app/src/main/java/com/finnvek/knittools/widget/CounterWidgetState.kt",
  );

  assert.ok(
    widgetMutationSurface.filePatterns.includes(
      "app/src/main/java/com/finnvek/knittools/data/storage/CounterLaunchTokenStore.kt",
    ),
  );
  assert.deepEqual(
    tokenMatches.map((match) => match.matchedPattern),
    ["Widget launch-token trust boundary"],
  );
  assert.deepEqual(
    stateMatches.map((match) => match.matchedPattern).sort(),
    [
      "Glance widget persisted state write",
      "Widget persisted DataStore write",
      "Widget persisted state boundary",
    ],
  );
});

test("flags widget broadcasts and repository mutation surfaces", () => {
  const content = `
class CounterWidgetActions : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) = Unit
  private suspend fun apply(repository: CounterRepository, projectId: Long) {
    repository.applyWidgetCountChange(projectId, true)
  }
}
fun button(context: Context) = actionSendBroadcast(CounterWidgetActions.incrementIntent(context))`;

  const matches = widgetMutationSurface.match(
    content,
    "app/src/main/java/com/finnvek/knittools/widget/CounterWidgetActions.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern).sort(),
    [
      "Android broadcast receiver entry point",
      "Glance widget broadcast action",
      "Widget counter repository mutation",
    ],
  );
});

test("checks every Android URI share independently", () => {
  const content = `
fun safeShare(uri: Uri) = Intent(Intent.ACTION_SEND).apply {
  putExtra(Intent.EXTRA_STREAM, uri)
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  clipData = ClipData.newRawUri("PDF", uri)
}

fun unsafeShare(uri: Uri) = Intent(Intent.ACTION_SEND).apply {
  putExtra(Intent.EXTRA_STREAM, uri)
  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}`;

  const matches = androidUriShareWithoutClipData.match(
    content,
    "app/src/main/java/com/finnvek/knittools/ui/PatternShare.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern),
    ["EXTRA_STREAM content URI share without ClipData"],
  );
});

test("flags broad external media FileProvider paths", () => {
  const content = `<paths><external-media-path name="media" path="." /></paths>`;

  const matches = fileproviderBroadPath.match(content, "app/src/main/res/xml/file_paths.xml");

  assert.deepEqual(
    matches.map((match) => match.matchedPattern),
    ['FileProvider path="." or equivalent broad directory'],
  );
});

test("flags FileProvider roots with a missing path and preserves narrow paths", () => {
  const file = "app/src/main/res/xml/file_paths.xml";
  assert.equal(fileproviderBroadPath.match('<paths><files-path name="files" /></paths>', file).length, 1);
  assert.deepEqual(fileproviderBroadPath.match('<paths><files-path name="files" path="exports/" /></paths>', file), []);
  assert.equal(fileproviderBroadPath.match('<paths><files-path name="files" path="exports/.." /></paths>', file).length, 1);
});

test("flags each exported Android component without crossing manifest tags", () => {
  const content = `
<manifest>
  <application>
    <activity android:name=".PrivateActivity" android:exported="false" />
    <provider android:name=".ExportedProvider" android:exported="true" />
    <activity-alias android:name=".ExportedAlias" android:exported="true" />
  </application>
</manifest>`;

  const matches = androidExportedComponent.match(content, "app/src/main/AndroidManifest.xml");

  assert.equal(matches.length, 2);
  assert.deepEqual(
    matches.flatMap((match) => match.lineNumbers),
    [5, 6],
  );
});

test("flags sensitive multiline Android log calls", () => {
  const content = `
Log.w(
  TAG,
  "Ravelry token refresh failed",
  error,
)`;

  const matches = sensitiveAndroidLog.match(
    content,
    "app/src/main/java/com/finnvek/knittools/data/remote/RavelryBackendClient.kt",
  );

  assert.deepEqual(
    matches.map((match) => match.matchedPattern),
    ["Sensitive term in Android log call"],
  );
});
