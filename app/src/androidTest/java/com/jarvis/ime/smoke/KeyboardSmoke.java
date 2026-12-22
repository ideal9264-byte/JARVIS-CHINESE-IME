package com.jarvis.ime.smoke;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

public final class KeyboardSmoke extends Instrumentation {
    private UiAutomation browser;
    private String pkg;
    private String mode;
    private boolean audioFixture;
    private long fixtureFinalMs;
    private final StringBuilder tapTrace = new StringBuilder();

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode = args == null ? "typing" : args.getString("mode", "typing");
        audioFixture = args != null && "1".equals(args.getString("audioFixture"));
        start();
    }

    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            pkg = getTargetContext().getPackageName();
            if ("installVoice".equals(mode)) {
                verifyModelDownloadResumes();
                results.putString("stream", "\nVerified Android model download and integrity\n");
                finish(Activity.RESULT_OK, results);
                return;
            }
            browser = getUiAutomation();
            AccessibilityServiceInfo config = browser.getServiceInfo();
            config.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            browser.setServiceInfo(config);
            // MainActivity deliberately marks its sample field no-personalized-learning;
            // production voice correctly refuses those fields. Use a separate debug fixture.
            Intent intent = "offlineVoice".equals(mode)
                ? new Intent().setClassName(pkg, "com.jarvis.ime.VoiceSmokeEditorActivity")
                : getTargetContext().getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent == null) throw new AssertionError("No launcher activity");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivitySync(intent);
            if ("offlineVoice".equals(mode)) {
                verifyOfflineQuietVoice();
                if (audioFixture) verifyFixtureDictation();
                results.putString("stream", "\nVerified offline Android microphone, silence and cancellation\n"
                    + (audioFixture ? "Verified offline Mandarin dictation committed once\nStop-to-text emulator, ms: " + fixtureFinalMs + "\n" : ""));
                finish(Activity.RESULT_OK, results);
                return;
            }
            tap(editor(null));
            String letterGeometry = verifyVisibleKeyboardAndEditor();
            capture("verified-letter-layout.png");
            if (!"typing".equals(mode)) throw new AssertionError("Unknown smoke mode: " + mode);
            if (select("展开候选", AccessibilityWindowInfo.TYPE_INPUT_METHOD) != null)
                throw new AssertionError("Idle keyboard showed candidates");
            letters("WODEGE");
            stagePrefix();
            require("我的ge", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            tap(stableChoice("哥"));
            require("看好了", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            letters("ZHESHISHA"); key("这是啥");
            key("切换到英文"); letters("ab");
            key("123"); key("1"); key("2"); key("返回");
            key("切换到中文"); letters("NIAHO");
            key("展开候选"); key("收起候选"); key("你好");
            key("请问");
            String expected = "我的哥这是啥ab12你好请问";
            editor(expected);
            capture("verified-editor.png");
            String continuousMetrics = verifyContinuousTyping(expected);
            capture("verified-continuous-editor.png");
            String correctionMetrics = verifyRecordedCorrections(expected);
            String beforeToolbar = expected + "我的哥看好了这才是输入法ab12".repeat(3) + "看着流畅纠错";
            verifyToolbar(beforeToolbar);
            String rawBase = beforeToolbar + "😀";
            String burstMetrics = measuredBurst("WHAT");
            key("确定");
            editor(rawBase + "what");
            burstMetrics += "; " + measuredBurst("NIHAO");
            long candidateStart = SystemClock.uptimeMillis();
            awaitVisible("你好", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            long candidateMs = SystemClock.uptimeMillis() - candidateStart;
            key("空格，长按语音，横滑移动光标");
            editor(rawBase + "what你好");
            capture("verified-literal-enter.png");
            key("空格，长按语音，横滑移动光标");
            editor(rawBase + "what你好 ");
            key("菜单");
            key("键盘选择");
            verifyModeSelected("拼音26键");
            capture("verified-picker-26.png");
            key("拼音9键");
            require("2 ABC", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            require("9 WXYZ", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            verifyNineGeometry();
            capture("verified-nine-key.png");
            key("6 MNO"); key("4 GHI");
            key("拼音 mi");
            require("米", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            capture("verified-nine-reading.png");
            editor(rawBase + "what你好 ");
            key("重输");
            require("@#", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            editor(rawBase + "what你好 ");
            key("6 MNO"); key("4 GHI");
            key("拼音 ni");
            require("你", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            key("空格，长按语音，横滑移动光标");
            editor(rawBase + "what你好 你");
            key("空格，长按语音，横滑移动光标");
            key("菜单"); key("键盘选择");
            verifyModeSelected("拼音9键");
            capture("verified-picker-9.png");
            key("拼音26键");
            require("Q", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            String mixedBase = rawBase + "what你好 你 ";
            editor(mixedBase);
            letters("WKAO");
            tapRankedCandidate("我靠", 1);
            editor(mixedBase + "我靠");
            letters("KDLM");
            tapRankedCandidate("看到了吗", 1);
            editor(mixedBase + "我靠看到了吗");
            letters("LIANX");
            stableChoice("联想");
            capture("verified-colloquial-candidates.png");
            tapRankedCandidate("联想", 3);
            editor(mixedBase + "我靠看到了吗联想");
            results.putString("stream", "\nVerified real Android keyboard taps: " + expected
                + "\nVerified visible Latin glyph geometry: " + letterGeometry
                + "\nVerified continuous typing, retyping and mode round trips: " + continuousMetrics
                + "\nVerified recorded typo ranking and exact commits: " + correctionMetrics
                + "\nVerified Chinese-mode WHAT then Enter commits literal English; Space still selects Chinese"
                + "\nVerified actual Android 9-key rail selection, 重输, geometry, selected keyboard mode and return to 26-key"
                + "\nVerified full mixed phrases WKAO→我靠, KDLM→看到了吗, LIANX→联想 in visible top ranks"
                + "\nMeasured uninterrupted tap bursts (Android emulator only): " + burstMetrics + "; candidate_visible_ms=" + candidateMs
                + "\nVerified actual Android toolbar taps: reorder, preserve, emoji insert, clipboard privacy and keyboard menu\n");
            finish(Activity.RESULT_OK, results);
        } catch (Throwable failure) {
            // Android's Log helper intentionally returns an empty string for DNS errors.
            java.io.StringWriter detail = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(detail));
            results.putString("stream", "\nIME smoke failure: " + detail
                + "\nTouch trace: " + tapTrace + "\nVisible test app/IME labels: " + (browser == null ? "(not started)" : visibleLabels()) + "\n");
            if (browser != null) capture("failure-live.png");
            finish(Activity.RESULT_CANCELED, results);
        }
    }

    private void verifyModelDownloadResumes() {
        android.content.Context context = getTargetContext();
        com.jarvis.ime.DialectModelStore store = com.jarvis.ime.DialectModelStore.INSTANCE;
        if (store.ready(context))
            throw new AssertionError("Model resume must start on a fresh app install");
        boolean[] pause = {false};
        try {
            store.download(context, () -> pause[0], (progress, status) -> {
                if (progress > 0) pause[0] = true;
                return kotlin.Unit.INSTANCE;
            });
            throw new AssertionError("Model store returned success despite interruption");
        } catch (Exception cause) {
            if (!(cause instanceof InterruptedException) || !pause[0])
                throw new AssertionError("Model download did not stop at the requested checkpoint", cause);
        }
        java.io.File dir = store.file(context, "model.int8.onnx").getParentFile();
        java.io.File cached = new java.io.File(dir, "model.int8.onnx.part-000");
        if (cached.length() != 8L * 1024 * 1024 || store.ready(context))
            throw new AssertionError("Interruption lost the completed 8 MiB part or marked a partial model ready");
        store.download(context, () -> false, (progress, status) -> kotlin.Unit.INSTANCE);
        if (!store.ready(context))
            throw new AssertionError("Resumed Android model did not become ready");
    }

    private void verifyOfflineQuietVoice() {
        if (android.provider.Settings.Global.getInt(getTargetContext().getContentResolver(),
                android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 1)
            throw new AssertionError("Airplane mode must be on before testing offline recording");
        final int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        letters("NIHAO");
        key("你好");
        editor("你好");
        longPressSpaceForVoice();
        require("正在听…说完点结束", ime);
        SystemClock.sleep(1200); // Emulator input is deliberately silent, not the host microphone.
        key("结束");
        require("语音输入", ime);
        SystemClock.sleep(750);
        editor("你好");
        longPressSpaceForVoice();
        require("正在听…说完点结束", ime);
        key("取消");
        require("语音输入", ime);
        SystemClock.sleep(750);
        editor("你好");
        letters("NIHAO");
        key("你好");
        editor("你好你好");
        capture("verified-offline-quiet-voice.png");
    }

    private void verifyFixtureDictation() throws java.io.IOException {
        final int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        final String original = "你好你好";
        editor(original);
        longPressSpaceForVoice();
        require("正在听…说完点结束", ime);
        java.io.File dir = getTargetContext().getFilesDir();
        java.io.File done = new java.io.File(dir, "voice-fixture-done");
        java.io.File ready = new java.io.File(dir, "voice-fixture-ready");
        if (done.exists() && !done.delete()) throw new AssertionError("Stale audio completion marker");
        if (!ready.createNewFile()) throw new AssertionError("Stale audio readiness marker");
        long deadline = SystemClock.uptimeMillis() + 55_000L;
        while (!done.isFile() && SystemClock.uptimeMillis() < deadline) {
            if (select(original, AccessibilityWindowInfo.TYPE_APPLICATION) == null)
                throw new AssertionError("An interim dictation wrote into the editor");
            SystemClock.sleep(150);
        }
        if (!done.isFile()) throw new AssertionError("Host fixture did not arrive");
        editor(original);
        long stoppedAt = SystemClock.uptimeMillis();
        key("结束");
        String expected = original + "开放时间早上9点至下午5点。";
        // The runner translates the ARM64 model on an x86_64 host. Keep the
        // exact-text gate; measure landing latency separately from correctness.
        long finalDeadline = stoppedAt + 45_000L;
        while (select(expected, AccessibilityWindowInfo.TYPE_APPLICATION) == null &&
                SystemClock.uptimeMillis() < finalDeadline) SystemClock.sleep(125);
        if (select(expected, AccessibilityWindowInfo.TYPE_APPLICATION) == null)
            throw new AssertionError("Exact Mandarin result missing after 45 seconds");
        fixtureFinalMs = SystemClock.uptimeMillis() - stoppedAt;
        SystemClock.sleep(800);
        editor(expected);
        capture("verified-offline-mandarin.png");
        longPressSpaceForVoice();
        require("正在听…说完点结束", ime);
        tap(editor("另一个输入框"));
        require("语音输入", ime);
        SystemClock.sleep(750);
        editor(expected);
        editor("另一个输入框");
    }

    private void longPressSpaceForVoice() {
        Rect space = require("空格", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, space);
        SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout() + 250L);
        send(down, MotionEvent.ACTION_UP, space);
    }

    // Physical touch sequence, not direct text injection. Compare the entire editor
    // after each round so wrong letters, duplicate commits and lost text all fail.
    private String verifyContinuousTyping(String committed) {
        int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        java.util.ArrayList<Long> candidateMs = new java.util.ArrayList<>();
        java.util.ArrayList<Long> switchMs = new java.util.ArrayList<>();
        for (int round = 0; round < 3; round++) {
            letters("WODEGE");
            tap(stableChoice("我的"));
            require("我的ge", ime);
            tap(stableChoice("哥"));
            editor(committed + "我的哥");
            // Retract the extra last letter, then choose the intended phrase.
            letters("KANHAOLEE");
            key("删除");
            long lastEdit = SystemClock.uptimeMillis();
            awaitVisible("展开候选", ime);
            Rect corrected = awaitVisible("看好了", ime);
            candidateMs.add(SystemClock.uptimeMillis() - lastEdit);
            tap(stableChoice("看好了"));
            letters("ZHECAISHI");
            key("这才是");
            letters("SRF");
            key("输入法");
            committed += "我的哥看好了这才是输入法";
            editor(committed);

            long switched = SystemClock.uptimeMillis();
            key("切换到英文");
            awaitVisible("切换到中文", ime);
            switchMs.add(SystemClock.uptimeMillis() - switched);
            letters("ab");
            key("123");
            key("1");
            key("2");
            key("返回");
            switched = SystemClock.uptimeMillis();
            key("切换到中文");
            awaitVisible("切换到英文", ime);
            switchMs.add(SystemClock.uptimeMillis() - switched);
            committed += "ab12";
            editor(committed);
        }
        return "rounds=3, candidate_visible_ms=" + candidateMs + ", switch_visible_ms=" + switchMs;
    }

    private String verifyRecordedCorrections(String base) {
        final int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        StringBuilder committed = new StringBuilder(base);
        for (int i = 0; i < 3; i++) committed.append("我的哥看好了这才是输入法ab12");
        // The bundled lexicon's top unchanged reading is not the synthetic
        // literal from the isolated composition test. Both readings must remain selectable.
        String[][] examples = {{"LANZHELIUCHANG", "看着流畅", "蓝这流畅"}, {"JIUCIO", "纠错", "就此哦"}};
        java.util.ArrayList<String> stats = new java.util.ArrayList<>();
        for (String[] item : examples) {
            letters(item[0]);
            long requested = SystemClock.uptimeMillis();
            Rect target;
            try { target = stableChoice(item[1]); }
            catch (AssertionError e) {
                throw new AssertionError(e.getMessage() + " after " + item[0] + "; " + visibleLabels(), e);
            }
            editor(committed.toString()); // Merely typing a typo must not replace editor text.
            Rect unchanged = select(item[2], ime);
            if (unchanged == null || unchanged.left >= target.left)
                throw new AssertionError("Literal reading lost its priority: " + item[2] + "; " + visibleLabels());
            java.util.Set<Integer> before = new java.util.HashSet<>();
            for (AccessibilityWindowInfo w : browser.getWindows())
                if (w.getType() == ime) collectChineseLeft(w.getRoot(), target, before);
            int rank = before.size() + 1;
            if (rank > 3) throw new AssertionError("Correction not in top three: " + item[1] + " rank " + rank);
            long visibleMs = SystemClock.uptimeMillis() - requested;
            tap(target);
            committed.append(item[1]);
            editor(committed.toString());
            stats.add(item[0] + " top=" + rank + " measured_ms=" + visibleMs);
        }
        return stats.toString();
    }


    private void verifyToolbar(String base) throws Exception {
        final int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        Rect originalVoice = require("语音输入", ime);
        Rect originalEmoji = require("表情", ime);
        if (originalVoice.centerX() >= originalEmoji.centerX())
            throw new AssertionError("Default toolbar is not voice then emoji");
        key("菜单");
        key("定制工具栏");
        require("1. 语音输入", ime);
        key("工具栏后移");
        require("1. 表情", ime);
        require("2. 语音输入", ime);
        java.io.File savedPrefs = new java.io.File(getTargetContext().getApplicationInfo().dataDir,
            "shared_prefs/ime_preferences.xml");
        long deadline = SystemClock.uptimeMillis() + 5000;
        boolean persisted = false;
        do {
            if (savedPrefs.isFile()) {
                try (java.io.FileInputStream stream = new java.io.FileInputStream(savedPrefs)) {
                    persisted = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                        .contains("表情|语音输入|剪贴板");
                }
                if (persisted) break;
            }
            SystemClock.sleep(30);
        } while (SystemClock.uptimeMillis() < deadline);
        if (!persisted) throw new AssertionError("Toolbar order not persisted to Android preferences");
        capture("verified-toolbar-order.png");
        key("‹");
        key("返回");
        require("Q", ime);
        Rect reorderedEmoji = stableChoice("表情");
        Rect reorderedVoice = stableChoice("语音输入");
        if (reorderedEmoji.centerX() >= reorderedVoice.centerX())
            throw new AssertionError("Keyboard toolbar did not reflect order: emoji=" + reorderedEmoji + ", voice=" + reorderedVoice);
        tap(reorderedEmoji);
        key("😀");
        editor(base + "😀");
        key("←");
        key("剪贴板");
        require("隐私输入框已禁用剪贴板历史", ime);
        key("隐私输入框已禁用剪贴板历史");
        key("菜单");
        // Use the menu entry, as the seventh toolbar icon is initially off-screen.
        key("键盘选择");
        require("拼音9键", ime);
        key("拼音26键");
        require("Q", ime);
        editor(base + "😀");
    }

    private void tapRankedCandidate(String label, int maxRank) {
        Rect target = stableChoice(label);
        java.util.Set<Integer> before = new java.util.HashSet<>();
        for (AccessibilityWindowInfo w : browser.getWindows())
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) collectChineseLeft(w.getRoot(), target, before);
        if (before.size() + 1 > maxRank)
            throw new AssertionError("Mixed phrase " + label + " rank " + (before.size()+1) + "; " + visibleLabels());
        tap(target);
    }

    private boolean hasSelected(AccessibilityNodeInfo node, String label) {
        if (node == null) return false;
        try {
            if (node.isVisibleToUser() && node.isSelected() && equalsTo(node.getPackageName(), pkg) &&
                (equalsTo(node.getContentDescription(), label) || equalsTo(node.getText(), label))) return true;
            for (int i=0; i<node.getChildCount(); i++) if (hasSelected(node.getChild(i), label)) return true;
            return false;
        } finally { node.recycle(); }
    }

    private void verifyModeSelected(String label) {
        require(label, AccessibilityWindowInfo.TYPE_INPUT_METHOD);
        for (AccessibilityWindowInfo window : browser.getWindows())
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD && hasSelected(window.getRoot(), label)) return;
        throw new AssertionError("Keyboard mode is not selected: " + label);
    }

    private void verifyNineGeometry() {
        int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        Rect left = require("，", ime), group = require("2 ABC", ime);
        Rect backspace = require("删除", ime), retype = require("重输", ime), enter = require("换行", ime);
        if (!(left.right <= group.left && group.right <= backspace.left &&
            backspace.bottom <= retype.top && retype.bottom <= enter.top &&
            enter.height() >= group.height() * 1.8f))
            throw new AssertionError("9-key rails / tall action geometry mismatch: " + left + ", " + group + ", " + enter);
    }

    private void collectChineseLeft(AccessibilityNodeInfo node, Rect target, java.util.Set<Integer> before) {
        if (node == null) return;
        try {
            if (node.isVisibleToUser() && node.isEnabled() && equalsTo(node.getPackageName(), pkg)) {
                CharSequence text = node.getText();
                if (text != null && text.toString().matches("[\\u3400-\\u9fff]+")) {
                    Rect bounds = new Rect();
                    node.getBoundsInScreen(bounds);
                    if (bounds.left < target.left && Math.abs(bounds.centerY() - target.centerY()) < target.height() / 4)
                        before.add(bounds.left);
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) collectChineseLeft(node.getChild(i), target, before);
        } finally {
            node.recycle();
        }
    }

    private Rect awaitVisible(String label, int type) {
        long deadline = SystemClock.uptimeMillis() + 15_000;
        do {
            Rect bounds = select(label, type);
            if (bounds != null) return bounds;
            SystemClock.sleep(16);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Missing after input: " + label);
    }

    private String verifyVisibleKeyboardAndEditor() {
        int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        Rect q = require("Q", ime);
        Rect w = require("W", ime);
        Rect p = require("P", ime);
        Rect field = editor(null);
        if (field.bottom > q.top)
            throw new AssertionError("Keyboard covers the editor: field " + field + ", keys " + q);
        android.graphics.Bitmap shot = browser.takeScreenshot();
        if (shot == null) throw new AssertionError("Can't verify rendered keys");
        StringBuilder metrics = new StringBuilder();
        try {
            for (Rect bounds : new Rect[]{q, w, p}) {
                int x = bounds.left + bounds.width() / 4;
                int y = bounds.top + bounds.height() / 5;
                int rgb = shot.getPixel(x, y);
                if (android.graphics.Color.red(rgb) < 240 || android.graphics.Color.green(rgb) < 240 ||
                    android.graphics.Color.blue(rgb) < 240)
                    throw new AssertionError("Blank or obscured key cap at " + bounds + ": 0x" + Integer.toHexString(rgb));
                int minY = bounds.bottom, maxY = bounds.top - 1;
                int minX = bounds.right, maxX = bounds.left - 1;
                for (int yy = bounds.top + bounds.height()/8; yy < bounds.bottom - bounds.height()/8; yy++) {
                    for (int xx = bounds.left + bounds.width()/14; xx < bounds.right - bounds.width()/14; xx++) {
                        int pixel = shot.getPixel(xx, yy);
                        if (android.graphics.Color.red(pixel) < 85 && android.graphics.Color.green(pixel) < 85
                            && android.graphics.Color.blue(pixel) < 85) {
                            minY = Math.min(minY, yy); maxY = Math.max(maxY, yy);
                            minX = Math.min(minX, xx); maxX = Math.max(maxX, xx);
                        }
                    }
                }
                int glyphHeight = maxY - minY + 1, glyphWidth = maxX - minX + 1;
                if (glyphHeight < bounds.height() * .25f || glyphHeight > bounds.height() * .55f ||
                        glyphWidth < bounds.width() * .20f || glyphWidth > bounds.width() * .85f)
                    throw new AssertionError("Unexpected visible letter geometry: key=" + bounds + ", glyph=" + glyphWidth + "x" + glyphHeight);
                metrics.append(bounds.width()).append("x").append(bounds.height()).append(" key, ")
                    .append(glyphWidth).append("x").append(glyphHeight).append(" glyph; ");
            }
        } finally {
            shot.recycle();
        }
        return metrics.toString();
    }

    private void stagePrefix() {
        final int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        Rect candidate = require("我的", ime);
        // Confirm the candidate's screen coordinates after the decoder's first
        // accessibility/layout event, not while the row is still moving.
        long deadline = SystemClock.uptimeMillis() + 2500;
        do {
            Rect previous = candidate;
            SystemClock.sleep(115);
            candidate = require("我的", ime);
            if (previous.equals(candidate)) break;
        } while (SystemClock.uptimeMillis() < deadline);
        tapTrace.append("prefix bound before tap: ").append(candidate).append("; ");
        capture("prefix-before.png");
        candidate = require("我的", ime);
        tapTrace.append("prefix bound at tap: ").append(candidate).append("; ");
        tap(candidate);
        SystemClock.sleep(260);
        tapTrace.append("prefix labels after tap: ").append(visibleLabels()).append("; ");
        capture("prefix-after.png");
    }

    private void capture(String name) {
        if (browser == null) return;
        android.graphics.Bitmap shot = browser.takeScreenshot();
        if (shot == null) return;
        try (java.io.FileOutputStream file = getTargetContext().openFileOutput(name, 0)) {
            shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file);
        } catch (Exception ex) {
            tapTrace.append("capture: ").append(ex.getClass().getSimpleName()).append("; ");
        } finally {
            shot.recycle();
        }
    }

    private String visibleLabels() {
        if (browser == null || pkg == null) return "(not connected)";
        StringBuilder out = new StringBuilder();
        try {
            for (AccessibilityWindowInfo window : browser.getWindows()) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION &&
                    window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                out.append(" window ").append(window.getType()).append(": ");
                appendLabels(window.getRoot(), out);
            }
        } catch (RuntimeException ex) {
            out.append(" (unavailable)");
        }
        return out.toString();
    }

    private void appendLabels(AccessibilityNodeInfo node, StringBuilder out) {
        if (node == null) return;
        try {
            if (out.length() > 2800 || !node.isVisibleToUser()) return;
            if (equalsTo(node.getPackageName(), pkg)) {
                CharSequence label = node.getText();
                if (label == null) label = node.getContentDescription();
                if (label != null && label.length() > 0) out.append('[').append(label).append(']');
            }
            for (int i = 0; i < node.getChildCount() && out.length() <= 2800; i++)
                appendLabels(node.getChild(i), out);
        } finally {
            node.recycle();
        }
    }

    private static boolean equalsTo(CharSequence value, String expected) {
        return value != null && expected.contentEquals(value);
    }

    private Rect scan(AccessibilityNodeInfo node, String label, boolean editor) {
        if (node == null) return null;
        try {
            if (node.isVisibleToUser() && node.isEnabled() && equalsTo(node.getPackageName(), pkg)) {
                boolean match = editor
                    ? equalsTo(node.getClassName(), "android.widget.EditText") &&
                        (label == null || equalsTo(node.getText(), label))
                    : equalsTo(node.getText(), label) || equalsTo(node.getContentDescription(), label);
                if (match) {
                    Rect r = new Rect();
                    node.getBoundsInScreen(r);
                    if (!r.isEmpty()) return r;
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                Rect bounds = scan(node.getChild(i), label, editor);
                if (bounds != null) return bounds;
            }
            return null;
        } finally {
            node.recycle();
        }
    }

    private Rect select(String name, int type) {
        for (AccessibilityWindowInfo window : browser.getWindows()) {
            if (window.getType() != type) continue;
            Rect bounds = scan(window.getRoot(), name, type == AccessibilityWindowInfo.TYPE_APPLICATION);
            if (bounds != null) return bounds;
        }
        return null;
    }

    private Rect require(String name, int type) {
        long deadline = SystemClock.uptimeMillis() + 15_000;
        do {
            Rect bounds = select(name, type);
            if (bounds != null) return bounds;
            SystemClock.sleep(125);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Missing visible control in window " + type + ": " + name);
    }

    private Rect editor(String expected) {
        return require(expected, AccessibilityWindowInfo.TYPE_APPLICATION);
    }

    // Accessibility can expose a new candidate name with its pre-layout bounds.
    // Touch only when the label's bounds agree across display frames; still
    // require the exact editor text and never retry a tap or replace typed text.
    private Rect stableChoice(String label) {
        int ime = AccessibilityWindowInfo.TYPE_INPUT_METHOD;
        long deadline = SystemClock.uptimeMillis() + 1600L;
        Rect previous = require(label, ime);
        long stableSince = SystemClock.uptimeMillis();
        do {
            SystemClock.sleep(35);
            Rect next = select(label, ime);
            if (!java.util.Objects.equals(next, previous)) stableSince = SystemClock.uptimeMillis();
            if (next != null && next.equals(previous) && SystemClock.uptimeMillis() - stableSince >= 120L) {
                tapTrace.append("stable ").append(label).append("=").append(next).append("; ");
                return next;
            }
            previous = next;
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Candidate never occupied a stable visible position: " + label);
    }

    private void key(String label) {
        Rect bounds = require(label, AccessibilityWindowInfo.TYPE_INPUT_METHOD);
        tapTrace.append(label).append("=").append(bounds).append("; ");
        tap(bounds);
    }

    private void letters(String word) {
        Rect[] centers = new Rect[word.length()];
        for (int i = 0; i < word.length(); i++)
            centers[i] = require(word.substring(i, i + 1), AccessibilityWindowInfo.TYPE_INPUT_METHOD);
        for (Rect r : centers) tap(r);
    }

    private String measuredBurst(String word) {
        Rect[] keys = new Rect[word.length()];
        for (int i = 0; i < word.length(); i++)
            keys[i] = require(word.substring(i, i + 1), AccessibilityWindowInfo.TYPE_INPUT_METHOD);
        long first = SystemClock.uptimeMillis();
        long previous = first;
        long maxGap = 0;
        for (int i = 0; i < keys.length; i++) {
            long now = SystemClock.uptimeMillis();
            if (i > 0) maxGap = Math.max(maxGap, now - previous);
            previous = now;
            tap(keys[i]);
        }
        return word + ": duration_ms=" + (SystemClock.uptimeMillis() - first) + ", max_start_gap_ms=" + maxGap;
    }

    private void tap(Rect r) {
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, r);
        send(down, MotionEvent.ACTION_UP, r);
    }

    private void send(long down, int action, Rect r) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
            r.exactCenterX(), r.exactCenterY(), 0);
        try {
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            if (!browser.injectInputEvent(event, true))
                throw new AssertionError("Could not send touch");
        } finally {
            event.recycle();
        }
    }
}
