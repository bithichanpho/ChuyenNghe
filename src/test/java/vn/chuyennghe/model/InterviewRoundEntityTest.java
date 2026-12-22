package vn.chuyennghe.model;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.model.entity.Interview;

import static org.junit.jupiter.api.Assertions.*;

class InterviewRoundEntityTest {
    @Test void displayTitleFallsBackToRoundNumber() {
        Interview i = new Interview(); i.setRoundNumber(3); assertEquals("Vòng 3", i.getDisplayTitle());
    }
}
