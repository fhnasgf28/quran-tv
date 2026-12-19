package com.keluarga.geminitv.ui;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.widget.TextView;

/**
 * Renders the iconic Google Gemini hero greeting with a Blue -> Violet -> Rose horizontal gradient.
 */
public final class GradientTextView extends TextView {

    public GradientTextView(Context context) {
        super(context);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        applyGradient();
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int lengthBefore, int lengthAfter) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter);
        applyGradient();
    }

    private void applyGradient() {
        CharSequence txt = getText();
        if (txt == null || txt.length() == 0) {
            return;
        }
        float textWidth = getPaint().measureText(txt.toString());
        if (textWidth <= 0f) {
            return;
        }
        LinearGradient shader = new LinearGradient(
                0f, 0f, textWidth, 0f,
                new int[] { 0xFF4B90FF, 0xFF9B72CB, 0xFFD96570 },
                new float[] { 0f, 0.52f, 1f },
                Shader.TileMode.CLAMP);
        getPaint().setShader(shader);
        invalidate();
    }
}
