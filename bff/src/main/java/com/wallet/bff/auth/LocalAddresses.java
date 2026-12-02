package com.wallet.bff.auth;

import lombok.experimental.UtilityClass;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Optional;
import java.util.regex.Pattern;

import static java.util.Objects.isNull;

/**
 * Which connections are "this machine" and "this network", for the personal mode. Pure: it reads the
 * address text it is given and nothing else. Only IP literals are understood (never a host name, which
 * would be a DNS lookup per request); anything else is not local.
 *
 * <p>An IPv4 address inside IPv6 ({@code ::ffff:192.168.0.10}) counts as the IPv4 address: that is how a
 * dual-stack server sees an IPv4 client.
 */
@UtilityClass
public class LocalAddresses {

    /** Four decimal numbers: {@code InetAddress.ofLiteral} would also take {@code 192.168.0} (= 192.168.0.0) and the like. */
    private static final Pattern DOTTED_QUAD = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    /** Hex groups, colons, an embedded IPv4 and an optional zone: no brackets, no port, no prefix length. */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]{2,45}(%[0-9A-Za-z._-]{1,32})?");

    /** The machine itself: {@code 127.0.0.0/8} and {@code ::1}. */
    public boolean isLoopback(String address) {
        return parse(address).map(InetAddress::isLoopbackAddress).orElse(false);
    }

    /**
     * The machine itself or its local network: loopback, private IPv4 ({@code 10/8}, {@code 172.16/12},
     * {@code 192.168/16}), link-local ({@code 169.254/16}, {@code fe80::/10}) and unique local IPv6 ({@code fc00::/7}).
     */
    public boolean isLocalNetwork(String address) {
        return parse(address).map(LocalAddresses::isLocalNetwork).orElse(false);
    }

    /**
     * The host a request names (the Host header without the port, as {@code getServerName} gives it):
     * {@code localhost} in any case, or an IP literal, with brackets or without for IPv6. Every other name is one
     * somebody else controls, and the personal mode refuses it (DNS rebinding: a page the browser opened points its
     * own domain at 127.0.0.1 and reads the Wallet as the same origin). Nothing is resolved.
     */
    public boolean isAddressLiteralOrLocalhost(String host) {
        if (isNull(host)) {
            return false;
        }
        String name = host.strip();
        if ("localhost".equalsIgnoreCase(name)) {
            return true;
        }
        if (name.startsWith("[") && name.endsWith("]")) {
            name = name.substring(1, name.length() - 1);
            return name.indexOf(':') >= 0 && parse(name).isPresent();
        }
        return parse(name).isPresent();
    }

    private static boolean isLocalNetwork(InetAddress address) {
        if (address instanceof Inet6Address) {
            // isSiteLocalAddress is the old fec0::/10, not the fc00::/7 that replaced it.
            return address.isLoopbackAddress() || address.isLinkLocalAddress() || isUniqueLocal(address.getAddress());
        }
        // The wildcard (0.0.0.0, ::) and the multicast ranges are no machine's own address.
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress();
    }

    private static boolean isUniqueLocal(byte[] ipv6) {
        return (ipv6[0] & 0xFE) == 0xFC;
    }

    private static Optional<InetAddress> parse(String address) {
        if (isNull(address)) {
            return Optional.empty();
        }
        String text = address.strip();
        if (!DOTTED_QUAD.matcher(text).matches() && !(text.indexOf(':') >= 0 && IPV6.matcher(text).matches())) {
            return Optional.empty();
        }
        try {
            return Optional.of(InetAddress.ofLiteral(text));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
