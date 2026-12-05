package com.minidayz.port;

/**
 * The game is fully OFFLINE. Everything that could talk to a server or open a web page is removed here.
 * Audit of the exported game: all 7 external hosts (account/store.bistudio.com, deltadna, Treasure Data,
 * hyperurl.co, vk.com, facebook.com) are reached ONLY through these functions.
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
