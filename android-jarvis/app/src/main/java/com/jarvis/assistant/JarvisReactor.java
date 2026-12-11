
package com.jarvis.assistant;

import android.content.Context;
import android.graphics.*;
import android.view.View;

public class JarvisReactor extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float angle = 0;
    private float speed = 0.5f;
    private int glow = Color.CYAN;

    public void setState(String state) {
        switch (state) {
            case "listening":
                speed = 2.0f;
                glow = Color.GREEN;
                break;
            case "thinking":
                speed = 3.5f;
                glow = Color.rgb(0, 150, 255);
                break;
            case "speaking":
                speed = 2.8f;
                glow = Color.CYAN;
                break;
            default:
                speed = 0.5f;
                glow = Color.rgb(0, 180, 220);
        }
        invalidate();
    }

    public JarvisReactor(Context context) {
        super(context);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float r = Math.min(x, y) * 0.82f;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(glow);

        canvas.drawCircle(x, y, r, paint);
        canvas.drawCircle(x, y, r * 0.70f, paint);
        canvas.drawCircle(x, y, r * 0.38f, paint);

        canvas.save();
        canvas.rotate(angle, x, y);

        RectF outer = new RectF(
            x-r, y-r, x+r, y+r);

        paint.setStrokeWidth(8);

        for (int i = 0; i < 6; i++) {
            canvas.drawArc(outer, i*60, 35, false, paint);
        }

        canvas.restore();

        canvas.save();
        canvas.rotate(-angle * 1.5f, x, y);

        float inner = r * 0.82f;
        RectF ring = new RectF(
            x-inner, y-inner, x+inner, y+inner);

        paint.setStrokeWidth(5);

        for (int i = 0; i < 4; i++) {
            canvas.drawArc(ring, i*90, 55, false, paint);
        }

        canvas.restore();

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(
            x, y, r * 0.36f,
            new int[]{Color.WHITE, glow, Color.TRANSPARENT},
            null, Shader.TileMode.CLAMP));

        canvas.drawCircle(x, y, r * 0.36f, paint);
        paint.setShader(null);

        angle = (angle + speed) % 360;
        postInvalidateOnAnimation();
    }
}
