package com.planwol.app;

import android.content.Context;
import android.graphics.PorterDuff;
import android.widget.ImageView;

/** Thin wrapper around the bundled Lucide vector icons. */
public final class Icon extends ImageView {
    public static final int DEVICE = 0;
    public static final int PLAN = 1;
    public static final int SETTINGS = 2;
    public static final int PUSH = 3;
    public static final int LANGUAGE = 4;
    public static final int PALETTE = 5;
    public static final int MOTION = 6;
    public static final int BACKGROUND = 7;
    public static final int INFO = 8;
    public static final int PLUS = 9;
    public static final int CHEVRON = 10;
    public static final int CHECK = 11;
    public static final int LINK = 12;
    public static final int MOON = 13;
    public static final int SUN = 14;
    public static final int PENCIL = 15;
    public static final int CALENDAR = 16;
    public static final int MORE = 17;
    public static final int POWER = 18;
    public static final int MONITOR = 19;

    private final int size;

    public Icon(Context context) {
        super(context);
        size = Math.round(24 * getResources().getDisplayMetrics().density);
        setScaleType(ScaleType.FIT_CENTER);
        setColorFilter(0xFF111111, PorterDuff.Mode.SRC_IN);
    }

    public Icon setType(int type) {
        int resource = 0;
        switch (type) {
            case DEVICE:
                resource = R.drawable.ic_lucide_device;
                break;
            case PLAN:
                resource = R.drawable.ic_lucide_plan;
                break;
            case SETTINGS:
                resource = R.drawable.ic_lucide_settings;
                break;
            case PUSH:
                resource = R.drawable.ic_lucide_push;
                break;
            case LANGUAGE:
                resource = R.drawable.ic_lucide_language;
                break;
            case PALETTE:
                resource = R.drawable.ic_lucide_palette;
                break;
            case MOTION:
                resource = R.drawable.ic_lucide_chevron;
                break;
            case BACKGROUND:
                resource = R.drawable.ic_lucide_background;
                break;
            case INFO:
                resource = R.drawable.ic_lucide_info;
                break;
            case PLUS:
                resource = R.drawable.ic_lucide_plus;
                break;
            case CHEVRON:
                resource = R.drawable.ic_lucide_chevron;
                break;
            case CHECK:
                resource = R.drawable.ic_lucide_check;
                break;
            case LINK:
                resource = R.drawable.ic_lucide_link;
                break;
            case MOON:
                resource = R.drawable.ic_lucide_moon;
                break;
            case SUN:
                resource = R.drawable.ic_lucide_sun;
                break;
            case PENCIL:
                resource = R.drawable.ic_lucide_pencil;
                break;
            case CALENDAR:
                resource = R.drawable.ic_lucide_calendar;
                break;
            case MORE:
                resource = R.drawable.ic_lucide_more;
                break;
            case POWER:
                resource = R.drawable.ic_lucide_power;
                break;
            case MONITOR:
                resource = R.drawable.ic_lucide_monitor;
                break;
            default:
                resource = R.drawable.ic_lucide_device;
                break;
        }
        setImageResource(resource);
        return this;
    }

    public Icon setIconColor(int color) {
        setColorFilter(color, PorterDuff.Mode.SRC_IN);
        return this;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(size, size);
    }
}
