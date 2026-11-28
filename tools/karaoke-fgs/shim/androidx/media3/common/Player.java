package androidx.media3.common;
public interface Player { MediaItem getCurrentMediaItem(); int getCurrentMediaItemIndex(); int getNextMediaItemIndex(); MediaItem getMediaItemAt(int i); long getCurrentPosition(); void replaceMediaItem(int i, MediaItem m); void seekTo(int i,long pos); }
