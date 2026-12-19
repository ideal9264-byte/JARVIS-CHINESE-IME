package com.jarvis.ime;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Debug-only, non-exported fixture for ordinary (not incognito) IME fields. */
public final class VoiceSmokeEditorActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFocusableInTouchMode(true);
        addEditor(root, "语音测试");
        addEditor(root, "另一个输入框");
        setContentView(root);
        final EditText first = (EditText) root.getChildAt(0);
        first.requestFocus();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void addEditor(LinearLayout root, String hint) {
        EditText editor = new EditText(this);
        editor.setId(View.generateViewId());
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setHint(hint);
        editor.setMinLines(2);
        editor.setSaveEnabled(false);
        editor.setOnClickListener(view -> getSystemService(InputMethodManager.class)
            .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT));
        root.addView(editor, new LinearLayout.LayoutParams(-1, -2));
    }
}
