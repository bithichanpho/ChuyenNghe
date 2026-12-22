package vn.chuyennghe.model.entity;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApplicationSnapshotTest {
    @Test void historyKeepsOriginalJobTitleAfterJobChanges() {
        Job job = new Job(); job.setTitle("Senior Java");
        Application application = new Application(); application.setJob(job); application.setSnapshotJobTitle("Junior Java");
        assertEquals("Junior Java", application.getHistoricalJobTitle());
    }

    @Test void oldApplicationFallsBackToCurrentJobWhenSnapshotIsNull() {
        Job job = new Job(); job.setTitle("Java Developer");
        Application application = new Application(); application.setJob(job);
        assertEquals("Java Developer", application.getHistoricalJobTitle());
    }
}
