package com.example.mocklocation;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import androidx.appcompat.widget.AppCompatImageView;

public class DragImageView extends AppCompatImageView {
    private float dragOffsetX, dragOffsetY;

    public DragImageView(Context context) { super(context); }
    public DragImageView(Context context, AttributeSet attrs) { super(context, attrs); }
    public DragImageView(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

    public void setDragOffset(float x, float y) {
        dragOffsetX = x;
        dragOffsetY = y;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (dragOffsetX != 0 || dragOffsetY != 0) {
            canvas.translate(dragOffsetX, dragOffsetY);
        }
        super.onDraw(canvas);
    }
}
