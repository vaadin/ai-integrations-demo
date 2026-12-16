package com.vaadin.demo.nordicsupply.ai.budget;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.UUID;
import java.util.regex.Pattern;

import com.vaadin.flow.server.VaadinRequest;

/**
 * Identifies who sends an AI request. The budget counts requests by the client IP address, and no log contains it.
 * <p>
 * Create a caller on the Vaadin request thread. The AI request itself runs on another thread, where no
 * {@link VaadinRequest} is available.
 */
public record Caller(UUID visit, String address) {

    static final String UNKNOWN = "-";

    /**
     * Matches a string that has only the characters of an IP address literal. {@link InetAddress#getByName} can start a
     * DNS lookup for other strings, so {@link #addressKey} does not pass them to it.
     */
    private static final Pattern IP_LITERAL = Pattern.compile("[0-9A-Fa-f:.]+");

    private static final int IPV6_BYTES = 16;

    /**
     * The length of an IPv6 /64 prefix in bytes. A household or a server usually gets a whole /64 network, so all
     * addresses in it count as one.
     */
    private static final int PREFIX_BYTES = 8;

    /**
     * Behind a reverse proxy the address is the client address from {@code X-Forwarded-For}, because
     * {@code application.properties} sets {@code server.forward-headers-strategy=native}.
     */
    public static Caller current(UUID visit) {
        var request = VaadinRequest.getCurrent();
        return new Caller(visit, request == null ? null : request.getRemoteAddr());
    }

    public String addressKey() {
        if (address == null) {
            return UNKNOWN;
        }
        if (address.indexOf(':') < 0) {
            return address;
        }
        // Remove the zone id of a link-local address, as in fe80::1%eth0.
        var zoneless = address.substring(0, address.indexOf('%') < 0 ? address.length() : address.indexOf('%'));
        if (!IP_LITERAL.matcher(zoneless).matches()) {
            return address;
        }
        try {
            var bytes = InetAddress.getByName(zoneless).getAddress();
            if (bytes.length == IPV6_BYTES) {
                return prefix(bytes);
            }
        } catch (UnknownHostException e) {
            // Not a valid IP address. Use the value unchanged.
        }
        return address;
    }

    private static String prefix(byte[] bytes) {
        var groups = new StringBuilder();
        for (int i = 0; i < PREFIX_BYTES; i += 2) {
            if (!groups.isEmpty()) {
                groups.append(':');
            }
            groups.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff)));
        }
        return groups + "::/64";
    }
}
