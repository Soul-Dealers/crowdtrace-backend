package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.internal.files.StorageKey;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.FileStorage;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.StoredObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Storage that tracks which keys exist and can fail one delete with a real checked exception. */
class RecordingFileStorage implements FileStorage {
    private final Set<String> stored = ConcurrentHashMap.newKeySet();
    private final Set<String> failNext = ConcurrentHashMap.newKeySet();

    void store(String key) { stored.add(key); }
    boolean contains(String key) { return stored.contains(key); }
    void failNextDelete(String key) { failNext.add(key); }
    void reset() { stored.clear(); failNext.clear(); }

    @Override
    public void put(StoredObject metadata, Path content) { stored.add(metadata.key().value()); }

    @Override
    public void delete(StorageKey key) throws IOException {
        if (failNext.remove(key.value())) {
            throw new IOException("simulated storage outage");
        }
        stored.remove(key.value());
    }
}
