package com.total.ai;

/** A server-authored, user-facing capability/option message. Never contains upstream error bodies. */
public final class ImageOperationException extends RuntimeException {
    private final boolean temporary;
    public ImageOperationException(String message) { this(message,false); }
    public ImageOperationException(String message,boolean temporary) { super(message);this.temporary=temporary; }
    public boolean isTemporary(){return temporary;}
}
