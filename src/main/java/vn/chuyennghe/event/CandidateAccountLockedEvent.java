package vn.chuyennghe.event;

/**
 * Phát sinh ngay trong transaction khóa tài khoản ứng viên.
 * ApplicationService xử lý event đồng bộ để dừng các pipeline tuyển dụng đang mở
 * và thông báo cho bên tuyển dụng, trong cùng transaction với thao tác lock account.
 */
public record CandidateAccountLockedEvent(Long candidateId, Long actorId) {
}
