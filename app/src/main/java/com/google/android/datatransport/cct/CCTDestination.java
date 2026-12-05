package com.google.android.datatransport.cct;

import com.google.android.datatransport.Encoding;
import com.google.android.datatransport.runtime.EncodedDestination;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Stand-in for the class of the same name in transport-backend-cct, which this app
 * leaves out (spec D2): ML Kit names it as the destination of its usage logs. No
 * endpoint and no sender: with no "cct" backend in the app, nothing addressed here
 * is ever uploaded. scripts/check-no-sender keeps it that way.
 */
public final class CCTDestination implements EncodedDestination {
    public static final CCTDestination INSTANCE = new CCTDestination();
    public static final CCTDestination LEGACY_INSTANCE = INSTANCE;
    private static final Set<Encoding> ENCODINGS = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(Encoding.of("proto"), Encoding.of("json"))));

    private CCTDestination() {}

    @Override public Set<Encoding> getSupportedEncodings() { return ENCODINGS; }
    @Override public String getName() { return "cct"; }
    @Override public byte[] getExtras() { return null; }
}
