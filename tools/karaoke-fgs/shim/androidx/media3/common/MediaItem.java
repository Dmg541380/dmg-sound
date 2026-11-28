package androidx.media3.common; import android.net.Uri; import android.os.Bundle;
public final class MediaItem {
  public static final class LocalConfiguration { public final Uri uri; LocalConfiguration(Uri u){uri=u;} }
  public static final class RequestMetadata { public final Bundle extras; public final Uri mediaUri; RequestMetadata(Uri u,Bundle b){mediaUri=u;extras=b;}
    public static final class Builder { Uri u; Bundle b; public Builder setMediaUri(Uri u){this.u=u;return this;} public Builder setExtras(Bundle b){this.b=b;return this;} public RequestMetadata build(){return new RequestMetadata(u,b);} } }
  public static final class MetadataStub { public CharSequence title; }
  public final String mediaId; public final LocalConfiguration localConfiguration; public final MetadataStub mediaMetadata; public final RequestMetadata requestMetadata;
  MediaItem(String id,Uri u,CharSequence title,RequestMetadata rm){mediaId=id;localConfiguration=u==null?null:new LocalConfiguration(u);mediaMetadata=new MetadataStub();mediaMetadata.title=title;requestMetadata=rm==null?new RequestMetadata(null,null):rm;}
  public static MediaItem of(String id,Uri u,String title){return new MediaItem(id,u,title,null);}
  public Builder buildUpon(){ return new Builder(this); }
  public static final class Builder { final MediaItem o; Uri u; RequestMetadata rm; Builder(MediaItem o){this.o=o;u=o.localConfiguration==null?null:o.localConfiguration.uri;rm=o.requestMetadata;}
    public Builder setUri(Uri u){this.u=u;return this;} public Builder setRequestMetadata(RequestMetadata r){this.rm=r;return this;} public MediaItem build(){return new MediaItem(o.mediaId,u,o.mediaMetadata.title,rm);} }
}
