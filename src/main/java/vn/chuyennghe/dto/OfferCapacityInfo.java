package vn.chuyennghe.dto;

/** Thông tin headcount dùng để hiển thị warning khi tạo offer. */
public record OfferCapacityInfo(
        int quantity,
        long acceptedCount,
        long pendingOfferCount,
        long availableSlots,
        boolean warningForNewOffer,
        boolean blocked
) {
    /** JavaBean-style accessors để Thymeleaf/Spring EL đọc record an toàn. */
    public boolean isWarningForNewOffer() {
        return warningForNewOffer;
    }

    public boolean isBlocked() {
        return blocked;
    }
}
