package com.souldealers.lastseen.modules.casefile;

public enum CaseFilePurpose {
    REPORT(FileVisibility.PRIVATE, "reports"),
    PHOTO(FileVisibility.PUBLIC, "photos"),
    SIGHTING_PHOTO(FileVisibility.PRIVATE, "sightings"),
    /** An applicant's badge photo or certificate; never attached to a case. */
    VERIFICATION_EVIDENCE(FileVisibility.PRIVATE, "verifications");

    private final FileVisibility visibility;
    private final String storagePrefix;

    CaseFilePurpose(FileVisibility visibility, String storagePrefix) {
        this.visibility = visibility;
        this.storagePrefix = storagePrefix;
    }

    public FileVisibility visibility() {
        return visibility;
    }

    public String storagePrefix() {
        return storagePrefix;
    }
}
