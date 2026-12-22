package vn.chuyennghe.repository;

import vn.chuyennghe.model.entity.ApplicationStatus;

public interface ApplicationStatusAnalyticsRow {
    ApplicationStatus getStatus();
    long getTotal();
}
