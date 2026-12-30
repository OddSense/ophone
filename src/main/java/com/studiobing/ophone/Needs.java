package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;

/** What's on the glass before something can work that needs the same browser as the websites. */
final class Needs {
    private Needs() {
    }

    static boolean there(Phone phone) {
        return phone.web.ready() && phone.web.state() != Web.State.DOWNLOADING;
    }

    /** @param no for whoever doesn't want it */
    static void draw(Canvas c, Phone phone, App app, Runnable no) {
        Web web = phone.web;
        boolean busy = web.state() == Web.State.DOWNLOADING;
        c.back();
        c.icon(app, Canvas.MIDDLE - 14, 34, 28);
        if (!Web.downloads()) c.lines(Canvas.say("no_chrome"), 70, 0.6F, Canvas.INK);
        else {
            c.lines(Canvas.say(busy ? "downloading" : web.state() == Web.State.FAILED ? "trouble" : "needs_download"), 70, 0.6F, Canvas.INK);
            if (busy) {
                float part = (float) web.progress();
                c.box(Canvas.MIDDLE - 27, 122, 54, 4, 2, Canvas.GRAY);
                c.box(Canvas.MIDDLE - 27, 122, Math.max(4, 54 * part), 4, 2, Canvas.BLUE);
                c.centered(Math.round(part * 100) + "%", Canvas.MIDDLE, 130, 0.5F, Canvas.SOFT);
            } else c.button(Canvas.say(web.state() == Web.State.FAILED ? "retry" : "download"), 118, Canvas.BLUE, web::download);
        }
        c.link(Canvas.say("not_now"), 139, no);
    }
}
