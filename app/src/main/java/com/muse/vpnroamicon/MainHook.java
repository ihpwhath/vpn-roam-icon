package com.muse.vpnroamicon;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.XResources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import de.robv.android.xposed.IXposedHookInitPackageResources;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_InitPackageResources;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookZygoteInit, IXposedHookInitPackageResources, IXposedHookLoadPackage {

    private static final String SYSTEMUI_PKG = "com.android.systemui";

    private static final Set<String> VPN_DRAWABLE_NAMES = new HashSet<>(Arrays.asList(
            "stat_sys_vpn_ic",
            "stat_sys_vpn",
            "stat_sys_vpn_darkmode",
            "stat_sys_vpn_tint",
            "stat_sys_branded_vpn"
    ));

    private static volatile boolean sLoggedIntercept = false;

    @Override
    public void initZygote(StartupParam startupParam) {
        try {
            XResources.setSystemWideReplacement("android", "drawable", "stat_sys_vpn_ic", makeLoader(null, null));
        } catch (Throwable t) {
            XposedBridge.log("VpnRoamIcon: system-wide replacement failed: " + t.getMessage());
        }
    }

    @Override
    public void handleInitPackageResources(XC_InitPackageResources.InitPackageResourcesParam resparam) {
        if (!SYSTEMUI_PKG.equals(resparam.packageName)) {
            return;
        }

        try {
            if (resparam.res.getIdentifier("stat_sys_vpn_ic", "drawable", "android") != 0) {
                resparam.res.setReplacement("android", "drawable", "stat_sys_vpn_ic", makeLoader(null, "stat_sys_vpn_ic"));
            }
        } catch (Throwable t) {
            XposedBridge.log("VpnRoamIcon: replace android/stat_sys_vpn_ic in SystemUI failed: " + t.getMessage());
        }

        for (String name : VPN_DRAWABLE_NAMES) {
            try {
                if (resparam.res.getIdentifier(name, "drawable", SYSTEMUI_PKG) != 0) {
                    resparam.res.setReplacement(SYSTEMUI_PKG, "drawable", name, makeLoader(null, name));
                }
            } catch (Throwable t) {
                XposedBridge.log("VpnRoamIcon: replace " + SYSTEMUI_PKG + "/" + name + " failed: " + t.getMessage());
            }
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!SYSTEMUI_PKG.equals(lpparam.packageName)) {
            return;
        }

        try {
            XposedHelpers.findAndHookMethod(
                    Icon.class,
                    "loadDrawable",
                    Context.class,
                    new IconLoadHook()
            );
            XposedBridge.log("VpnRoamIcon: Icon.loadDrawable hook installed in SystemUI");
        } catch (Throwable t) {
            XposedBridge.log("VpnRoamIcon: failed to install loadDrawable hook: " + t.getMessage());
        }
    }

    private static final class IconLoadHook extends XC_MethodHook {
        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            try {
                Icon icon = (Icon) param.thisObject;
                if (icon == null || icon.getType() != Icon.TYPE_RESOURCE) {
                    return;
                }
                int resId = icon.getResId();
                String resPkg = icon.getResPackage();
                Context ctx = (Context) param.args[0];
                if (ctx == null || resId == 0) {
                    return;
                }
                Resources res = (resPkg == null || resPkg.isEmpty())
                        ? ctx.getResources()
                        : ctx.getPackageManager().getResourcesForApplication(resPkg);
                String entryName = res.getResourceEntryName(resId);
                if (VPN_DRAWABLE_NAMES.contains(entryName)) {
                    Drawable replacement = loadSystemRoamingIcon(ctx, res, entryName);
                    if (replacement != null) {
                        if (!sLoggedIntercept) {
                            sLoggedIntercept = true;
                            XposedBridge.log("VpnRoamIcon: intercepted " + entryName + " load, returned roaming icon");
                        }
                        param.setResult(replacement);
                    }
                }
            } catch (Throwable t) {
                XposedBridge.log("VpnRoamIcon: loadDrawable hook error: " + t.getMessage());
            }
        }
    }

    private static XResources.DrawableLoader makeLoader(final Context ctx, final String targetVpnName) {
        return new RoamingDrawableLoader(ctx, targetVpnName);
    }

    private static final class RoamingDrawableLoader extends XResources.DrawableLoader {
        private final Context ctx;
        private final String targetVpnName;

        RoamingDrawableLoader(Context ctx, String targetVpnName) {
            this.ctx = ctx;
            this.targetVpnName = targetVpnName;
        }

        @Override
        public Drawable newDrawable(XResources res, int id) {
            return loadSystemRoamingIcon(ctx, res, targetVpnName);
        }
    }

    private static Drawable loadSystemRoamingIcon(Context ctx, Resources fallbackRes, String targetVpnName) {
        boolean dark = isDarkVariant(targetVpnName);
        if (dark) {
            try {
                Resources sysUiRes = fallbackRes;
                if (ctx != null) {
                    try {
                        sysUiRes = ctx.getPackageManager().getResourcesForApplication(SYSTEMUI_PKG);
                    } catch (Throwable ignored) {
                    }
                }
                if (sysUiRes != null) {
                    int roamId = sysUiRes.getIdentifier("stat_sys_data_connected_roam_darkmode", "drawable", SYSTEMUI_PKG);
                    if (roamId != 0) {
                        Drawable d = sysUiRes.getDrawable(roamId, ctx != null ? ctx.getTheme() : null);
                        if (d != null) {
                            return d;
                        }
                    }
                }
            } catch (Throwable t) {
                XposedBridge.log("VpnRoamIcon: loadSystemRoamingIcon failed, using drawn R: " + t.getMessage());
            }
        }
        return makeRoamingIcon(fallbackRes, dark);
    }

    private static boolean isDarkVariant(String targetVpnName) {
        return "stat_sys_vpn_darkmode".equals(targetVpnName);
    }

    private static Drawable makeRoamingIcon(Resources res, boolean darkIcon) {
        float density = (res != null && res.getDisplayMetrics() != null)
                ? res.getDisplayMetrics().density
                : 3.0f;
        int size = Math.max(18, Math.round(14.5f * density));
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        int fgColor = darkIcon ? 0xD9000000 : 0xF2FFFFFF;
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(fgColor);
        float radius = size * 0.44f;
        canvas.drawCircle(size / 2f, size / 2f, radius, bgPaint);

        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(size * 0.62f);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float y = size / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText("R", size / 2f, y, textPaint);

        return new BitmapDrawable(res, bmp);
    }
}
