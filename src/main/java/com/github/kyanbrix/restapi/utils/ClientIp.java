package com.github.kyanbrix.restapi.utils;

import jakarta.servlet.http.HttpServletRequest;

/** Works out the visitor's IP address. */
public final class ClientIp {

    private ClientIp() {
    }

    /**
     * The connection's address, unless {@code headerName} names a proxy header (e.g. CF-Connecting-IP)
     * that is present; then its first value. Only configure a header when a proxy that sets it is in
     * front of the app, otherwise users could send a fake one.
     */
    public static String resolve(HttpServletRequest request, String headerName) {
        if (headerName != null && !headerName.isBlank()) {
            String value = request.getHeader(headerName);
            if (value != null && !value.isBlank()) {
                return value.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
