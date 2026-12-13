package com.nexus.core.common;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import net.devh.boot.grpc.server.interceptor.GrpcGlobalServerInterceptor;
import org.springframework.beans.factory.annotation.Value;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@GrpcGlobalServerInterceptor
public class GrpcInternalAuthInterceptor implements ServerInterceptor {

    private final byte[] expectedTokenBytes;

    public GrpcInternalAuthInterceptor(@Value("${app.security.internal-token}") String expectedToken) {
        this.expectedTokenBytes = expectedToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next
    ) {
        String providedToken = headers.get(RequestContext.GRPC_INTERNAL_TOKEN);
        if (providedToken == null
                || !MessageDigest.isEqual(expectedTokenBytes, providedToken.getBytes(StandardCharsets.UTF_8))) {
            call.close(
                    Status.UNAUTHENTICATED.withDescription("Invalid or missing x-internal-token"),
                    new Metadata()
            );
            return new ServerCall.Listener<>() {
            };
        }
        return next.startCall(call, headers);
    }
}
