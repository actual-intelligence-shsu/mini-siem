package edu.shsu.minisiem.ingestion;

import java.util.List;

/** Small checks for the source types listed in the System Design. */
public final class SourceAdapters {
    private SourceAdapters() { }

    public static List<SourceAdapter> all() {
        return List.of(new IdentityAdapter(), new MfaAdapter(), new WindowsAdapter(),
                new LinuxAdapter(), new NetworkAdapter(), new DnsAdapter());
    }

    private static void require(String value, String field) {
        if (value == null) {
            throw new InvalidRecordException("Missing required " + field);
        }
    }

    public static class IdentityAdapter implements SourceAdapter {
        public boolean supports(String category) { return category.equals("IAM"); }
        public void validate(NormalizedEvent event) { require(event.accountKey(), "account_key"); }
    }

    public static class MfaAdapter implements SourceAdapter {
        public boolean supports(String category) { return category.equals("MFA"); }
        public void validate(NormalizedEvent event) { require(event.accountKey(), "account_key"); }
    }

    public static class WindowsAdapter implements SourceAdapter {
        public boolean supports(String category) { return category.equals("WINDOWS"); }
        public void validate(NormalizedEvent event) { require(event.host(), "host"); }
    }

    public static class LinuxAdapter implements SourceAdapter {
        public boolean supports(String category) { return category.equals("LINUX"); }
        public void validate(NormalizedEvent event) { require(event.host(), "host"); }
    }

    public static class NetworkAdapter implements SourceAdapter {
        public boolean supports(String category) {
            return category.equals("FIREWALL") || category.equals("WEB_GATEWAY")
                    || category.equals("NETWORK");
        }
        public void validate(NormalizedEvent event) {
            require(event.srcIp(), "src_ip");
            require(event.dstIp(), "dst_ip");
        }
    }

    public static class DnsAdapter implements SourceAdapter {
        public boolean supports(String category) { return category.equals("DNS"); }
        public void validate(NormalizedEvent event) { require(event.domain(), "domain"); }
    }
}
