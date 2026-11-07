package com.lodestar.fetch;

import com.lodestar.config.AppProperties;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

@Component
public class SsrfGuard {

    private final AppProperties properties;

    public SsrfGuard(AppProperties properties) {
        this.properties = properties;
    }

    public void check(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException ex) {
            throw new FetchException("Invalid URL: " + url, ex);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new FetchException("Only http and https URLs are allowed");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new FetchException("URL must contain a host");
        }
        if (uri.getUserInfo() != null) {
            throw new FetchException("URL userinfo is not allowed");
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException ex) {
            throw new FetchException("Could not resolve host " + host, ex);
        }
        for (InetAddress address : addresses) {
            if (!isAllowed(address)) {
                throw new FetchException("Blocked address " + address.getHostAddress()
                        + " for host " + host);
            }
        }
    }

    private boolean isAllowed(InetAddress address) {
        if (properties.fetch().allowPrivateAddresses()) {
            return true;
        }
        return !(address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()
                || isUniqueLocal(address)
                || isCarrierGradeNat(address));
    }

    private boolean isUniqueLocal(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }

    private boolean isCarrierGradeNat(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 4
                && (bytes[0] & 0xff) == 100
                && (bytes[1] & 0xc0) == 64;
    }
}
