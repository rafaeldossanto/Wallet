package com.wallet.bff.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Which connections are this machine and this network, for the personal mode. */
class LocalAddressesTest {

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "127.1.2.3", "::1", "0:0:0:0:0:0:0:1", "::ffff:127.0.0.1"})
    void theMachineItselfIsLoopback(String address) {
        assertThat(LocalAddresses.isLoopback(address)).isTrue();
        assertThat(LocalAddresses.isLocalNetwork(address)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"192.168.0.10", "10.0.0.1", "172.16.0.1", "fe80::1", "fd00::1", "8.8.8.8", "2001:db8::1", "::ffff:192.168.0.10"})
    void theNetworkIsNotTheMachine(String address) {
        assertThat(LocalAddresses.isLoopback(address)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "10.0.0.1", "10.255.255.254",
            "172.16.0.1", "172.31.255.254",
            "192.168.0.10", "192.168.255.1",
            "169.254.10.20",
            "fe80::1", "fe80::abcd:1%2", "febf::1",
            "fc00::1", "fd00::1", "fdff:ffff::1",
            "::ffff:192.168.0.10", "::ffff:10.1.2.3", "::ffff:169.254.1.1"})
    void privateLinkLocalAndUniqueLocalAddressesAreLocal(String address) {
        assertThat(LocalAddresses.isLocalNetwork(address)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "8.8.8.8", "1.1.1.1", "203.0.113.20", "198.51.100.1",
            "172.15.255.255", "172.32.0.1", "192.167.1.1", "192.169.1.1", "11.0.0.1", "169.253.1.1", "100.64.0.1",
            "2001:db8::1", "2606:4700::1111", "fec0::1", "fe00::1", "fb00::1", "fe::1", "ff02::1",
            "::ffff:8.8.8.8", "::ffff:172.32.0.1",
            "0.0.0.0", "::", "255.255.255.255", "224.0.0.1"})
    void everythingElseIsNot(String address) {
        assertThat(LocalAddresses.isLocalNetwork(address)).isFalse();
        assertThat(LocalAddresses.isLoopback(address)).isFalse();
    }

    /** A host name would be a DNS lookup per request, and it is not an address the connection could have. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "localhost", "example.com", "192.168.0", "192.168.0.256", "not an ip", "192.168.0.1/24", "[::1]"})
    void whatIsNotAnIpLiteralIsNotLocal(String address) {
        assertThat(LocalAddresses.isLocalNetwork(address)).isFalse();
        assertThat(LocalAddresses.isLoopback(address)).isFalse();
    }

    /** The host a request names: only this PC's own name or an address, so a name an attacker controls never gets in. */
    @ParameterizedTest
    @ValueSource(strings = {"localhost", "LOCALHOST", "LocalHost", "127.0.0.1", "192.168.0.10", "8.8.8.8", "::1", "[::1]",
            "[fe80::1]", "[2001:db8::1]", "::ffff:192.168.0.10"})
    void localhostAndAddressLiteralsAreAllowedHosts(String host) {
        assertThat(LocalAddresses.isAddressLiteralOrLocalhost(host)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "evil.example", "localhost.evil.example", "evil.example.", "192.168.0.10.evil.example", "127.0.0.1.nip.io",
            "meu-pc.local", "localhost.", "localhost:8080", "127.0.0.1:8080", "[::1", "::1]", "[127.0.0.1]", "192.168.0", "0x7f.0.0.1",
            "2130706433", "[evil.example]", "wallet", "10.0.0.1/8"})
    void everyOtherNameIsNot(String host) {
        assertThat(LocalAddresses.isAddressLiteralOrLocalhost(host)).isFalse();
    }
}
