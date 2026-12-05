package id.lokal.videoplayer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.viewpager.widget.ViewPager;

/** ViewPager yang geserannya bisa dikunci (dipakai saat mode pilih). */
public class LockableViewPager extends ViewPager {
    private boolean swipeEnabled = true;

    public LockableViewPager(Context c) { super(c); }

    public LockableViewPager(Context c, AttributeSet a) { super(c, a); }

    public void setSwipeEnabled(boolean enabled) { swipeEnabled = enabled; }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return swipeEnabled && super.onInterceptTouchEvent(ev);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        return swipeEnabled && super.onTouchEvent(ev);
    }
}
