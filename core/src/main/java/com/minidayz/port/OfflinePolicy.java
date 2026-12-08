package com.minidayz.port;

/**
 * The game is fully OFFLINE. All external URLs, telemetry endpoints, OAuth login requests, and
 * social/promo redirect handlers have been stripped from {@code data.js}, and this policy acts
 * as runtime defense-in-depth so no network request or external browser navigation can ever run.
 * AJAX "RequestFile" (bundled local files only, via Engine.assets) and its OnComplete/OnError triggers are kept:
 * with Request/Post removed, nothing can ever complete from a network source.
 */
public final class OfflinePolicy {
    private OfflinePolicy() {}

    /** Functions that are never executed: actions are skipped, conditions are false. */
    public static boolean removed(String fn) {
        return fn.equals("AJAX.acts.Request") || fn.equals("AJAX.acts.Post") || fn.equals("AJAX.acts.SetHeader")
                || fn.equals("AJAX.acts.SetTimeout")
                || fn.equals("Browser.acts.GoToURL") || fn.equals("Browser.acts.GoToURLWindow") || fn.equals("Browser.acts.ExecJs")
                || fn.equals("Browser.acts.Reload") || fn.equals("Browser.cnds.OnUpdateReady") || fn.equals("Browser.cnds.IsDownloadingUpdate");
    }

    /** The account-login screen only exists to check a licence on a server: entering it goes straight to the menu. */
    public static String redirectLayout(String requested) {
        return "Login".equals(requested) ? "Menu" : requested;
    }
}
