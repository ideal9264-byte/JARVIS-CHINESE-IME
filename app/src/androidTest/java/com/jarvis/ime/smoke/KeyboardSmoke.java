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
    private final StringBuilder tapTrace = new StringBuilder();

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            pkg = getTargetContext().getPackageName();
            browser = getUiAutomation();
            AccessibilityServiceInfo config = browser.getServiceInfo();
            config.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            browser.setServiceInfo(config);
            Intent intent = getTargetContext().getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent == null) throw new AssertionError("No launcher activity");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivitySync(intent);
            tap(editor(null));
            require("Q", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            if (select("展开候选", AccessibilityWindowInfo.TYPE_INPUT_METHOD) != null)
                throw new AssertionError("Idle keyboard showed candidates");
            letters("WODEGE");
            stagePrefix();
            require("我的ge", AccessibilityWindowInfo.TYPE_INPUT_METHOD);
            key("哥");
            letters("ZHESHISHA"); key("这是啥");
            key("切换到英文"); letters("ab");
            key("123"); key("1"); key("2"); key("返回");
            key("切换到中文"); letters("NIHAO");
            key("展开候选"); key("收起候选"); key("你好");
            String expected = "我的哥这是啥ab12你好";
            editor(expected);
            results.putString("stream", "\nVerified real Android keyboard taps: " + expected + "\n");
            finish(Activity.RESULT_OK, results);
        } catch (Throwable failure) {
            results.putString("stream", "\nIME smoke failure: " + android.util.Log.getStackTraceString(failure)
                + "\nVisible test app/IME labels: " + visibleLabels() + "\n");
            capture("failure-live.png");
            finish(Activity.RESULT_CANCELED, results);
        }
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
            if (node.isVisibleToUser() && equalsTo(node.getPackageName(), pkg)) {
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
