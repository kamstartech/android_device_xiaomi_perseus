package com.nethunter.phosh;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class LiveGraphView extends View {
    private final Paint paint = new Paint();
    private final Path path = new Path();
    private final List<Float> dataPoints = new ArrayList<>();
    private final int MAX_POINTS = 50;

    public LiveGraphView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(context.getResources().getColor(R.color.primary));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4f);
        paint.setAntiAlias(true);
        
        for (int i = 0; i < MAX_POINTS; i++) dataPoints.add(0f);
    }

    public void setRealDataPoint(float value) {
        dataPoints.remove(0);
        dataPoints.add(value);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (dataPoints.isEmpty()) return;

        float width = getWidth();
        float height = getHeight();
        float xStep = width / (MAX_POINTS - 1);

        path.reset();
        for (int i = 0; i < dataPoints.size(); i++) {
            float x = i * xStep;
            float y = height - (dataPoints.get(i) / 100f * height);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        canvas.drawPath(path, paint);
    }
}
