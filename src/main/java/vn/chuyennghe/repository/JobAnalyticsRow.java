package vn.chuyennghe.repository;

public interface JobAnalyticsRow {
    Long getJobId();
    String getTitle();
    long getViews();
    long getApplications();
    long getAccepted();
    int getQuantity();
}
