package com.souldealers.lastseen.modules.casefile.internal.storage;

import com.souldealers.lastseen.modules.casefile.FileVisibility;
import com.souldealers.lastseen.modules.casefile.internal.files.StorageKey;

public record StoredObject(StorageKey key, FileVisibility visibility, String contentType,
                           long sizeBytes, String checksumSha256) {
    @Override
    public String toString() {
        return "StoredObject[visibility=" + visibility + ", contentType=" + contentType
                + ", sizeBytes=" + sizeBytes + ", key=redacted, checksumSha256=redacted]";
    }
}
