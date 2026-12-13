package com.nexus.core.common;

import io.grpc.Metadata;

public final class RequestContext {

    public static final String HEADER_REQUEST_ID = "x-request-id";
    public static final String HEADER_USER_ID = "x-user-id";
    public static final String HEADER_INTERNAL_TOKEN = "x-internal-token";

    public static final String ATTR_REQUEST_ID = "nexus.requestId";
    public static final String ATTR_USER_ID = "nexus.userId";

    public static final Metadata.Key<String> GRPC_REQUEST_ID =
            Metadata.Key.of(HEADER_REQUEST_ID, Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> GRPC_USER_ID =
            Metadata.Key.of(HEADER_USER_ID, Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> GRPC_INTERNAL_TOKEN =
            Metadata.Key.of(HEADER_INTERNAL_TOKEN, Metadata.ASCII_STRING_MARSHALLER);

    private RequestContext() {
    }
}
