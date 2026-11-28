package com.dmg.sound;

import android.content.Context;

/** Botón de descarga de una canción: flecha, anillo de progreso o marca de "descargada". */
final class DownloadButton extends IconView implements Downloads.Listener {

    private Track track;

    DownloadButton(Context c) {
        super(c, Icons.DOWNLOAD, Ui.MUTED);
        setScale(0.5f);
    }

    void setTrack(Track t) {
        track = t;
        paint();
    }

    Track track() {
        return track;
    }

    @Override
    public void onDownloadsChanged() {
        paint();
    }

    private void paint() {
        if (track == null || !track.isYoutube()) {
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        float pr = Downloads.progress(track.id);
        if (pr >= 0f) {
            setType(Icons.DOWNLOAD);
            setColor(Ui.WHITE);
            setProgress(pr);
        } else if (Downloads.has(track.id)) {
            setType(Icons.CHECK);
            setColor(Theme.accent());
            setProgress(-1f);
        } else {
            setType(Icons.DOWNLOAD);
            setColor(Ui.MUTED);
            setProgress(-1f);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Downloads.addListener(this);
        paint();
    }

    @Override
    protected void onDetachedFromWindow() {
        Downloads.removeListener(this);
        super.onDetachedFromWindow();
    }
}
