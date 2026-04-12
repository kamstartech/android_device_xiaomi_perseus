package com.nethunter.phosh;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class PieChartView extends View {
    private final Paint paint = new Paint();
    private final RectF rectF = new RectF();
    private float percentage = 0;
    private String label = "";

    public PieChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setAntiAlias(true);
    }

    public void setData(float percentage, String label) {
        this.percentage = percentage;
        this.label = label;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        float radius = Math.min(width, height) / 2 * 0.8f;
        
        rectF.set(width/2 - radius, height/2 - radius, width/2 + radius, height/2 + radius);

        // Draw Background (Free Space)
        paint.setColor(0x33FFFFFF);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(width/2, height/2, radius, paint);

        // Draw Used Slice
        paint.setColor(getResources().getColor(R.color.primary));
        canvas.drawArc(rectF, -90, (percentage / 100f) * 360, true, paint);

        // Label
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(24f);
        paint.setTextAlign(android.graphics.Paint.Align.CENTER);
        canvas.drawText(label, width/2, height/2 + radius + 30, paint);
        canvas.drawText((int)percentage + "% Used", width/2, height/2 + 10, paint);
    }
}
