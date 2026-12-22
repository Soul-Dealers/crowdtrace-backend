package com.souldealers.crowdtracebackend.modules.casefile;

public interface HomeCasesService {
    /** The first call of a UTC day picks and stores that day's rotation; later calls read it. */
    PublicHomeResponse getHome();
}
