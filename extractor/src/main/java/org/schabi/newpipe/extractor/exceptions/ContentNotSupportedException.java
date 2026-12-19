package org.schabi.newpipe.extractor.exceptions;

/** @deprecated Retained for plugins compiled against earlier 1.x APIs. */
@Deprecated
public class ContentNotSupportedException extends ParsingException {
    public ContentNotSupportedException(final String message) {
        super(message);
    }

    public ContentNotSupportedException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
