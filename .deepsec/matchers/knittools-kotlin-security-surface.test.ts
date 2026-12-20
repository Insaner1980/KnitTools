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
