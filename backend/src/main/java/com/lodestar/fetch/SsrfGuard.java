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
        return isPublicAddress(address) && !hasBlockedEmbeddedIpv4(address);
    }

    private boolean isPublicAddress(InetAddress address) {
        return !(address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()
                || isUniqueLocal(address)
                || isCarrierGradeNat(address));
    }

    private boolean hasBlockedEmbeddedIpv4(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes.length != 16) {
            return false;
        }
        if (isIpv4Compatible(bytes)) {
            return isBlockedIpv4(bytes, 12);
        }
        if (isNat64(bytes)) {
            return isBlockedIpv4(bytes, 12);
        }
        if (is6to4(bytes)) {
            return isBlockedIpv4(bytes, 2);
        }
        if (isTeredo(bytes)) {
            return isBlockedIpv4(bytes, 4) || isBlockedTeredoClient(bytes);
        }
        return false;
    }

    private boolean isBlockedTeredoClient(byte[] bytes) {
        byte[] client = new byte[4];
        for (int i = 0; i < client.length; i++) {
            client[i] = (byte) ~bytes[12 + i];
        }
        return isBlockedIpv4(client, 0);
    }

    private boolean isBlockedIpv4(byte[] bytes, int offset) {
        byte[] ipv4 = {bytes[offset], bytes[offset + 1], bytes[offset + 2], bytes[offset + 3]};
        try {
            return !isPublicAddress(InetAddress.getByAddress(ipv4));
        } catch (UnknownHostException ex) {
            return true;
        }
    }

    private boolean isIpv4Compatible(byte[] bytes) {
        return allZero(bytes, 0, 12);
    }

    private boolean isNat64(byte[] bytes) {
        return (bytes[0] & 0xff) == 0x00
                && (bytes[1] & 0xff) == 0x64
                && (bytes[2] & 0xff) == 0xff
                && (bytes[3] & 0xff) == 0x9b
                && allZero(bytes, 4, 12);
    }

    private boolean is6to4(byte[] bytes) {
        return (bytes[0] & 0xff) == 0x20 && (bytes[1] & 0xff) == 0x02;
    }

    private boolean isTeredo(byte[] bytes) {
        return (bytes[0] & 0xff) == 0x20
                && (bytes[1] & 0xff) == 0x01
                && bytes[2] == 0
                && bytes[3] == 0;
    }

    private boolean allZero(byte[] bytes, int from, int to) {
        for (int i = from; i < to; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return true;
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
