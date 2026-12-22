package vn.chuyennghe.service;

import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobStatus;

/**
 * Single source of truth for Job status transitions.
 *
 * Business services must use this helper for every runtime transition so that
 * the transition graph declared by {@link JobStatus} cannot be bypassed by a
 * direct {@code setStatus(...)} call.
 */
public final class JobStateMachine {

    private JobStateMachine() {
    }

    public static JobStatus transition(Job job, JobStatus target) {
        if (job == null || job.getStatus() == null) {
            throw new BadRequestException("Tin tuyển dụng không có trạng thái hợp lệ.");
        }
        if (target == null) {
            throw new BadRequestException("Trạng thái tin tuyển dụng mới không hợp lệ.");
        }

        JobStatus current = job.getStatus();
        if (current == target) {
            return current;
        }
        if (!current.canTransitionTo(target)) {
            throw new BadRequestException("Không thể chuyển tin tuyển dụng từ “"
                    + current.getLabel() + "” sang “" + target.getLabel() + "”.");
        }

        job.setStatus(target);
        return target;
    }

    public static void assertCanTransition(JobStatus current, JobStatus target) {
        if (current == null) {
            throw new BadRequestException("Trạng thái tin tuyển dụng hiện tại không hợp lệ.");
        }
        if (target == null || (!current.equals(target) && !current.canTransitionTo(target))) {
            throw new BadRequestException("Chuyển trạng thái tin tuyển dụng không hợp lệ.");
        }
    }
}
