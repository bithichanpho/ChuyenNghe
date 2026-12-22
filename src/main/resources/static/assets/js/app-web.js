/* =====================================================================
   CHUYỆN NGHỀ (Spring Boot) — app-web.js
   Tương tác nhẹ phía trình duyệt: menu mobile, hiệu ứng xuất hiện,
   tự ẩn thông báo flash, đồng bộ xem trước form CV / tin tuyển dụng.
   ===================================================================== */
(function () {
  'use strict';
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  document.addEventListener('DOMContentLoaded', function () {

    /* Menu mobile */
    var toggle = $('.nav-toggle');
    var drawer = $('#navDrawer');
    if (toggle && drawer) {
      toggle.addEventListener('click', function () {
        drawer.classList.toggle('open');
        toggle.setAttribute('aria-expanded', drawer.classList.contains('open'));
      });
      drawer.addEventListener('click', function (e) { if (e.target === drawer) { drawer.classList.remove('open'); } });
    }

    /* Hiệu ứng xuất hiện khi cuộn */
    if ('IntersectionObserver' in window) {
      var io = new IntersectionObserver(function (entries) {
        entries.forEach(function (e) { if (e.isIntersecting) { e.target.classList.add('is-in'); io.unobserve(e.target); } });
      }, { threshold: 0.06 });
      $$('.reveal').forEach(function (el) { io.observe(el); });
    }


    /* ================================================================
       Validation UX chung
       - Tắt popup validation mặc định của trình duyệt.
       - Kiểm tra từng field khi rời khỏi ô / đổi select.
       - Khi người dùng sửa, lỗi biến mất ngay khi field hợp lệ.
       - Khi submit, giữ nguyên toàn bộ giá trị; chỉ chặn submit và focus ô lỗi đầu tiên.
       ================================================================ */
    var scoreLabels = {
      skillScore: 'Kỹ năng',
      experienceScore: 'Kinh nghiệm',
      technicalScore: 'Kỹ thuật',
      interviewScore: 'Phỏng vấn',
      cultureFitScore: 'Culture fit'
    };
    var clientMessage = function (input) {
      var scoreLabel = scoreLabels[input.name];
      if (scoreLabel) {
        if (input.validity.valueMissing) return 'Vui lòng nhập điểm ' + scoreLabel + '.';
        if (input.validity.badInput || input.validity.typeMismatch) return 'Điểm ' + scoreLabel + ' phải là số từ 0 đến 10.';
        if (input.validity.rangeUnderflow) return 'Điểm ' + scoreLabel + ' không được nhỏ hơn 0.';
        if (input.validity.rangeOverflow) return 'Điểm ' + scoreLabel + ' không được lớn hơn 10.';
        if (input.validity.stepMismatch) return 'Điểm ' + scoreLabel + ' chỉ được nhập tối đa 2 chữ số thập phân.';
      }
      if (input.validity.valueMissing) return input.type === 'file' ? 'Vui lòng chọn tệp.' : 'Vui lòng nhập/chọn giá trị.';
      if (input.validity.typeMismatch) return input.type === 'email' ? 'Email chưa đúng định dạng.' : (input.type === 'url' ? 'URL chưa đúng định dạng.' : 'Giá trị chưa đúng định dạng.');
      if (input.validity.patternMismatch) return 'Giá trị chưa đúng định dạng yêu cầu.';
      if (input.validity.rangeUnderflow) return 'Giá trị nhỏ hơn mức cho phép.';
      if (input.validity.rangeOverflow) return 'Giá trị lớn hơn mức cho phép.';
      if (input.validity.stepMismatch) return 'Giá trị chưa đúng bước / định dạng cho phép.';
      if (input.validity.badInput) return 'Giá trị không đúng định dạng.';
      if (input.validity.tooLong) return 'Nội dung vượt quá số ký tự cho phép.';
      return input.validationMessage || 'Giá trị không hợp lệ.';
    };
    var getField = function (input) {
      return input && input.closest ? input.closest('.field, .sb-field, .check') : null;
    };
    var setClientError = function (input, message) {
      var field = getField(input);
      if (!field) return;
      field.classList.add('field--error');
      var error = field.querySelector('.client-field-error');
      if (!error) {
        error = document.createElement('div');
        error.className = 'field-error client-field-error';
        field.appendChild(error);
      }
      error.textContent = message || clientMessage(input);
      input.dataset.clientTouched = 'true';
    };
    var clearClientError = function (input) {
      var field = getField(input);
      if (!field) return;
      var error = field.querySelector('.client-field-error');
      if (error) error.remove();
      if (!field.querySelector('.field-error:not(.client-field-error)')) field.classList.remove('field--error');
    };
    var nativeValidateField = function (input, force) {
      if (!input || input.disabled || input.readOnly || input.type === 'hidden' || input.type === 'submit' || input.type === 'button') return true;
      if (!force && input.dataset.clientTouched !== 'true') return true;
      var stringTypes = ['text', 'email', 'url', 'search', 'tel'];
      if (input.required && stringTypes.indexOf(input.type) >= 0 && input.value.trim() === '') {
        setClientError(input, input.dataset.requiredMessage || 'Vui lòng nhập giá trị.');
        return false;
      }
      if (input.required && input.tagName === 'TEXTAREA' && input.value.trim() === '') {
        setClientError(input, input.dataset.requiredMessage || 'Vui lòng nhập giá trị.');
        return false;
      }
      if (input.checkValidity()) { clearClientError(input); return true; }
      setClientError(input, clientMessage(input));
      return false;
    };

    $$('form').forEach(function (form) {
      if (form.dataset.nativeValidation === 'keep') return;
      form.setAttribute('novalidate', 'novalidate');
      var inputs = $$('input, select, textarea', form).filter(function (input) {
        return !input.disabled && input.type !== 'hidden' && input.type !== 'submit' && input.type !== 'button';
      });
      inputs.forEach(function (input) {
        input.addEventListener('blur', function () { nativeValidateField(input, true); });
        input.addEventListener('change', function () { nativeValidateField(input, true); });
        input.addEventListener('input', function () {
          if (input.dataset.clientTouched === 'true') nativeValidateField(input, true);
        });
      });
      form.addEventListener('submit', function (event) {
        var firstInvalid = null;
        inputs.forEach(function (input) {
          if (!nativeValidateField(input, true)) firstInvalid = firstInvalid || input;
        });
        if (firstInvalid) {
          event.preventDefault();
          firstInvalid.focus();
        }
      });
    });

    /* ================================================================
       Form phỏng vấn: hình thức văn phòng / online + kiểm tra Zoom/Meet
       ================================================================ */
    var interviewForm = $('#interviewForm');
    if (interviewForm) {
      var locationType = $('#locationType', interviewForm);
      var officeFields = $('#officeFields', interviewForm);
      var officeAddress = $('#officeAddress', interviewForm);
      var onlineFields = $('#onlineFields', interviewForm);
      var meetingType = $('#meetingType', interviewForm);
      var meetingUrl = $('#meetingUrl', interviewForm);
      var scheduledAt = $('#scheduledAt', interviewForm);
      var interviewer = $('#interviewerUserId', interviewForm);
      var note = $('#note', interviewForm);
      var status = $('#status', interviewForm);
      var result = $('#result', interviewForm);
      var employerInterviewInfoDialog = $('#employerInterviewRescheduleInfoDialog');

      var validateMeetingUrl = function () {
        if (!meetingUrl || !meetingType || meetingUrl.disabled) return true;
        var value = meetingUrl.value.trim();
        var kind = meetingType.value;
        if (!value) { setClientError(meetingUrl, 'Vui lòng nhập link họp trực tuyến.'); return false; }
        if (!/^https:\/\/[^\s]+$/i.test(value)) { setClientError(meetingUrl, 'Link phải bắt đầu bằng https:// và không chứa khoảng trắng.'); return false; }
        var ok = false;
        try {
          var u = new URL(value);
          var host = (u.hostname || '').toLowerCase();
          var path = u.pathname || '';
          if (kind === 'GOOGLE_MEET') ok = host === 'meet.google.com' && /^\/[A-Za-z0-9-]{3,50}\/?$/.test(path);
          if (kind === 'ZOOM') ok = (host === 'zoom.us' || /\.zoom\.us$/.test(host)) && (/^\/j\/\d{8,14}\/?$/.test(path) || /^\/my\/[A-Za-z0-9._-]+\/?$/.test(path));
        } catch (e) { ok = false; }
        if (!ok) {
          setClientError(meetingUrl, kind === 'ZOOM'
            ? 'Link Zoom chưa đúng format. Ví dụ: https://us06web.zoom.us/j/1234567890'
            : 'Link Google Meet chưa đúng format. Ví dụ: https://meet.google.com/abc-defg-hij');
          return false;
        }
        clearClientError(meetingUrl);
        return true;
      };

      var showEmployerInterviewInfo = function () {
        if (employerInterviewInfoDialog && typeof employerInterviewInfoDialog.showModal === 'function') {
          employerInterviewInfoDialog.showModal();
          employerInterviewInfoDialog.setAttribute('aria-hidden', 'false');
        }
      };

      $$('[data-employer-interview-info-close]').forEach(function (button) {
        button.addEventListener('click', function () {
          if (employerInterviewInfoDialog) employerInterviewInfoDialog.close();
        });
      });
      if (employerInterviewInfoDialog) {
        employerInterviewInfoDialog.addEventListener('click', function (event) {
          if (event.target === employerInterviewInfoDialog) employerInterviewInfoDialog.close();
        });
      }

      var validateEmployerScheduleNotice = function () {
        if (!scheduledAt || !scheduledAt.value) return true;
        var selected = new Date(scheduledAt.value);
        if (Number.isNaN(selected.getTime())) return true;
        var original = scheduledAt.getAttribute('data-original-scheduled-at') || '';
        var isUpdate = !!original;
        var changed = !isUpdate || scheduledAt.value !== original;
        if (!changed) return true;
        var minimum = new Date(Date.now() + 3 * 60 * 60 * 1000);
        if (selected.getTime() < minimum.getTime()) {
          setClientError(scheduledAt, isUpdate
            ? 'Thời gian phỏng vấn mới phải cách thời điểm hiện tại ít nhất 3 giờ.'
            : 'Thời gian phỏng vấn phải cách thời điểm hiện tại ít nhất 3 giờ.');
          return false;
        }
        return true;
      };

      var validateInterviewCrossFields = function () {
        var firstInvalid = null;
        if (!locationType || !locationType.value) {
          if (locationType) { setClientError(locationType, 'Vui lòng chọn hình thức phỏng vấn.'); firstInvalid = firstInvalid || locationType; }
        } else if (locationType.value === 'OFFICE') {
          if (!officeAddress || !officeAddress.value.trim()) {
            if (officeAddress) { setClientError(officeAddress, 'Vui lòng nhập địa chỉ văn phòng.'); firstInvalid = firstInvalid || officeAddress; }
          } else if (officeAddress.value.trim().length > 250) {
            setClientError(officeAddress, 'Địa chỉ văn phòng không được vượt quá 250 ký tự.');
            firstInvalid = firstInvalid || officeAddress;
          }
        } else if (locationType.value === 'ONLINE') {
          if (!meetingType || !meetingType.value) {
            if (meetingType) { setClientError(meetingType, 'Vui lòng chọn Zoom hoặc Google Meet.'); firstInvalid = firstInvalid || meetingType; }
          }
          if (!validateMeetingUrl()) firstInvalid = firstInvalid || meetingUrl;
        }
        if (status && result && ['COMPLETED','CANCELLED','NO_SHOW'].indexOf(status.value) >= 0 && !result.value.trim()) {
          setClientError(result, 'Vui lòng nhập kết quả hoặc lý do khi kết thúc lịch phỏng vấn.');
          firstInvalid = firstInvalid || result;
        }
        return firstInvalid;
      };

      var syncLocationMode = function (clearIrrelevant) {
        var isOffice = locationType && locationType.value === 'OFFICE';
        if (officeFields) officeFields.style.display = isOffice ? '' : 'none';
        if (onlineFields) onlineFields.style.display = isOffice ? 'none' : '';
        if (officeAddress) {
          officeAddress.required = !!isOffice;
          officeAddress.disabled = !isOffice;
        }
        if (meetingType) {
          meetingType.required = !isOffice;
          meetingType.disabled = !!isOffice;
        }
        if (meetingUrl) {
          meetingUrl.required = !isOffice;
          meetingUrl.disabled = !!isOffice;
        }
        if (clearIrrelevant) {
          if (isOffice) {
            if (meetingType) meetingType.value = '';
            if (meetingUrl) meetingUrl.value = '';
            clearClientError(meetingType); clearClientError(meetingUrl);
          } else {
            if (officeAddress) officeAddress.value = '';
            clearClientError(officeAddress);
          }
        }
      };

      if (locationType) locationType.addEventListener('change', function () {
        clearClientError(locationType);
        syncLocationMode(true);
        validateInterviewCrossFields();
      });
      if (meetingType) meetingType.addEventListener('change', function () {
        clearClientError(meetingType);
        if (meetingUrl && meetingUrl.value.trim()) validateMeetingUrl();
      });
      if (meetingUrl) {
        meetingUrl.addEventListener('blur', validateMeetingUrl);
        meetingUrl.addEventListener('input', function () { if (meetingUrl.dataset.clientTouched === 'true') validateMeetingUrl(); });
      }
      if (officeAddress) officeAddress.addEventListener('blur', function () { nativeValidateField(officeAddress, true); validateInterviewCrossFields(); });
      if (scheduledAt) scheduledAt.addEventListener('blur', function () {
        nativeValidateField(scheduledAt, true);
        if (scheduledAt.value) {
          var selected = new Date(scheduledAt.value);
          if (Number.isNaN(selected.getTime()) || selected <= new Date()) {
            setClientError(scheduledAt, 'Thời gian phỏng vấn phải ở tương lai.');
          } else {
            validateEmployerScheduleNotice();
            var original = scheduledAt.getAttribute('data-original-scheduled-at') || '';
            var infoShown = scheduledAt.getAttribute('data-reschedule-info-shown') === 'true';
            if ((!original || scheduledAt.value !== original) && !infoShown) {
              showEmployerInterviewInfo();
              scheduledAt.setAttribute('data-reschedule-info-shown', 'true');
            }
          }
        }
      });

      /* Lỗi trả về từ server phải biến mất ngay khi người dùng sửa đúng field đó. */
      $$('input, select, textarea', interviewForm).forEach(function (input) {
        var clearServerError = function () {
          var field = getField(input);
          if (!field) return;
          $$('.field-error:not(.client-field-error)', field).forEach(function (error) { error.remove(); });
          if (!field.querySelector('.field-error')) field.classList.remove('field--error');
        };
        input.addEventListener('input', clearServerError);
        input.addEventListener('change', clearServerError);
      });

      syncLocationMode(false);
      interviewForm.addEventListener('submit', function (event) {
        var firstInvalid = null;
        $$('input, select, textarea', interviewForm).forEach(function (input) {
          if (!input.disabled && !nativeValidateField(input, true)) firstInvalid = firstInvalid || input;
        });

        if (scheduledAt && scheduledAt.value) {
          var selected = new Date(scheduledAt.value);
          if (Number.isNaN(selected.getTime()) || selected <= new Date()) {
            setClientError(scheduledAt, 'Thời gian phỏng vấn phải ở tương lai.');
            firstInvalid = firstInvalid || scheduledAt;
          } else if (!validateEmployerScheduleNotice()) {
            firstInvalid = firstInvalid || scheduledAt;
            showEmployerInterviewInfo();
          }
        }
        var crossInvalid = validateInterviewCrossFields();
        firstInvalid = firstInvalid || crossInvalid;
        if (firstInvalid) {
          event.preventDefault();
          firstInvalid.focus();
        }
      });
    }

    /* CV modal — mở hồ sơ ứng viên ở kích thước lớn, có PDF viewer nếu có CV file. */
    var openCvDialog = function (id) {
      var dialog = document.getElementById(id);
      if (!dialog || typeof dialog.showModal !== 'function') return;
      dialog.showModal();
      dialog.setAttribute('aria-hidden', 'false');
      $$('iframe[data-cv-src]', dialog).forEach(function (frame) {
        if (!frame.getAttribute('src')) {
          frame.setAttribute('src', frame.getAttribute('data-cv-src'));
        }
      });
    };
    $$('[data-cv-open]').forEach(function (button) {
      button.addEventListener('click', function () {
        openCvDialog(button.getAttribute('data-cv-target'));
      });
    });
    $$('dialog[data-cv-modal], dialog.cv-modal').forEach(function (dialog) {
      $$('[data-modal-close]', dialog).forEach(function (button) {
        button.addEventListener('click', function () { dialog.close(); });
      });
      dialog.addEventListener('click', function (event) {
        if (event.target === dialog) dialog.close();
      });
      dialog.addEventListener('close', function () { dialog.setAttribute('aria-hidden', 'true'); });
    });
    if (window.location.hash.indexOf('#cvModal-') === 0) {
      openCvDialog(decodeURIComponent(window.location.hash.substring(1)));
    }

    /* ================================================================
       Employer — cập nhật trạng thái ứng viên
       - Chỉ hiện ô lý do khi chọn REJECTED (Chưa phù hợp).
       - Lưu chỉ bật khi trạng thái thay đổi hoặc cần nhập feedback.
       - Trạng thái hiện tại không bị gửi lại như một transition giả.
       ================================================================ */
    $$('form.candidate-status-form').forEach(function (form) {
      var select = $('.candidate-status-select', form);
      var reasonField = $('.candidate-status-reason', form);
      var reasonInput = reasonField ? $('input[name="reason"]', reasonField) : null;
      var saveButton = $('.candidate-status-save', form);
      var initialStatus = form.getAttribute('data-initial-status') || (select ? select.value : '');

      var sync = function () {
        if (!select) return;
        var rejected = select.value === 'REJECTED';
        if (reasonField) {
          var visibleReason = rejected || reasonField.getAttribute('data-show-reason') === 'true';
          reasonField.classList.toggle('is-visible', visibleReason);
          form.classList.toggle('has-reason', visibleReason);
        }
        if (reasonInput) {
          reasonInput.required = rejected;
          if (!rejected && !reasonField.classList.contains('field--error')) {
            reasonInput.value = '';
          }
        }
        if (saveButton) {
          var changed = select.value !== initialStatus;
          var ready = rejected ? reasonInput && reasonInput.value.trim().length > 0 : changed;
          saveButton.disabled = !ready;
        }
      };

      if (select) select.addEventListener('change', sync);
      if (reasonInput) reasonInput.addEventListener('input', sync);
      form.addEventListener('submit', function (event) {
        sync();
        if (!select || select.value === initialStatus) {
          event.preventDefault();
          return;
        }
        if (select.value === 'REJECTED' && (!reasonInput || !reasonInput.value.trim())) {
          event.preventDefault();
          if (reasonInput) {
            reasonInput.required = true;
            reasonInput.focus();
          }
        }
      });
      sync();
    });


    /* ================================================================
       Candidate — phản hồi lịch phỏng vấn
       - Xác nhận: submit ngay.
       - Đổi lịch: chỉ mở popup, trong popup mới chọn ngày/giờ + lý do.
       - Từ chối: chỉ mở popup, trong popup mới nhập lý do.
       - Nếu server redirect về vì validation lỗi, tự mở lại đúng popup.
       ================================================================ */
    var rescheduleDialog = $('#candidateRescheduleDialog');
    var declineDialog = $('#candidateDeclineDialog');
    var rescheduleForm = $('#candidateRescheduleForm');
    var declineForm = $('#candidateDeclineForm');
    var rescheduleAt = $('#candidateRescheduleRequestedAt');
    var rescheduleReason = $('#candidateRescheduleReason');
    var declineReason = $('#candidateDeclineReason');
    var modalState = $('#candidateInterviewModalState');

    var openCandidateInterviewDialog = function (type, button) {
      var dialog = type === 'reschedule' ? rescheduleDialog : declineDialog;
      var form = type === 'reschedule' ? rescheduleForm : declineForm;
      if (!dialog || !form || !button || typeof dialog.showModal !== 'function') return;

      form.setAttribute('action', button.getAttribute('data-interview-action') || '');
      var title = button.getAttribute('data-interview-title') || 'Lịch phỏng vấn';
      var scheduled = button.getAttribute('data-interview-scheduled') || '—';
      var meta = $('#' + (type === 'reschedule' ? 'candidateRescheduleMeta' : 'candidateDeclineMeta'));
      if (meta) meta.textContent = title + ' · lịch hiện tại: ' + scheduled;

      if (type === 'reschedule') {
        var requestedValue = modalState ? (modalState.getAttribute('data-reschedule-requested-at') || '') : '';
        var reasonValue = modalState ? (modalState.getAttribute('data-reschedule-reason') || '') : '';
        if (requestedValue && rescheduleAt) rescheduleAt.value = requestedValue;
        if (reasonValue && rescheduleReason) rescheduleReason.value = reasonValue;
        if (rescheduleAt) {
          var minNotice = new Date(Date.now() + 3 * 60 * 60 * 1000);
          var local = new Date(minNotice.getTime() - minNotice.getTimezoneOffset() * 60000);
          rescheduleAt.min = local.toISOString().slice(0, 16);
        }
      } else {
        var declineValue = modalState ? (modalState.getAttribute('data-decline-reason') || '') : '';
        if (declineValue && declineReason) declineReason.value = declineValue;
      }

      dialog.showModal();
      dialog.setAttribute('aria-hidden', 'false');
      var first = type === 'reschedule' ? rescheduleAt : declineReason;
      if (first) setTimeout(function () { first.focus(); }, 30);
    };

    if (rescheduleForm) {
      rescheduleForm.addEventListener('submit', function (event) {
        if (!rescheduleAt || !rescheduleAt.value) return;
        var proposed = new Date(rescheduleAt.value);
        var minimum = new Date(Date.now() + 3 * 60 * 60 * 1000);
        if (proposed.getTime() < minimum.getTime()) {
          event.preventDefault();
          var error = $('#candidateRescheduleRequestedAtError');
          if (!error) {
            error = document.createElement('div');
            error.id = 'candidateRescheduleRequestedAtError';
            error.className = 'field-error';
            rescheduleAt.insertAdjacentElement('afterend', error);
          }
          error.textContent = 'Thời gian đề xuất phải cách thời điểm hiện tại ít nhất 3 giờ.';
          rescheduleAt.focus();
        }
      });
    }

    $$('[data-interview-reschedule]').forEach(function (button) {
      button.addEventListener('click', function () { openCandidateInterviewDialog('reschedule', button); });
    });
    $$('[data-interview-decline]').forEach(function (button) {
      button.addEventListener('click', function () { openCandidateInterviewDialog('decline', button); });
    });

    $$('[data-interview-modal-close]').forEach(function (button) {
      button.addEventListener('click', function () {
        var dialog = button.closest('dialog');
        if (dialog) dialog.close();
      });
    });
    [rescheduleDialog, declineDialog].forEach(function (dialog) {
      if (!dialog) return;
      dialog.addEventListener('click', function (event) {
        if (event.target === dialog) dialog.close();
      });
      dialog.addEventListener('close', function () {
        dialog.setAttribute('aria-hidden', 'true');
      });
    });

    if (modalState) {
      var rescheduleErrorId = modalState.getAttribute('data-reschedule-id');
      var declineErrorId = modalState.getAttribute('data-decline-id');
      var escapeId = function (value) { return window.CSS && typeof window.CSS.escape === 'function' ? window.CSS.escape(value) : String(value).replace(/[^a-zA-Z0-9_-]/g, '\\$&'); };
      if (rescheduleErrorId && rescheduleErrorId !== 'null') {
        var rb = document.querySelector('[data-interview-reschedule][data-interview-id="' + escapeId(rescheduleErrorId) + '"]');
        if (rb) setTimeout(function () { openCandidateInterviewDialog('reschedule', rb); }, 40);
      } else if (declineErrorId && declineErrorId !== 'null') {
        var db = document.querySelector('[data-interview-decline][data-interview-id="' + escapeId(declineErrorId) + '"]');
        if (db) setTimeout(function () { openCandidateInterviewDialog('decline', db); }, 40);
      }
    }

    /* ================================================================ */

    /* Đồng bộ số thông báo mới trên web (polling nhẹ mỗi 20 giây). */
    var notificationLink = $('.notification-link');
    if (notificationLink) {
      var lastNotificationCount = Number((($('.notification-badge') || {}).textContent || '0').trim()) || 0;
      var refreshNotificationCount = function () {
        fetch('/notifications/unread-count', { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
          .then(function (r) { if (!r.ok) throw new Error('notification'); return r.json(); })
          .then(function (count) {
            count = Number(count) || 0;
            var badge = $('.notification-badge', notificationLink);
            if (count > 0 && !badge) {
              badge = document.createElement('span');
              badge.className = 'badge badge--danger notification-badge';
              notificationLink.appendChild(document.createTextNode(' '));
              notificationLink.appendChild(badge);
            }
            if (badge) {
              badge.textContent = String(count);
              badge.style.display = count > 0 ? '' : 'none';
            }
            lastNotificationCount = count;
          })
          .catch(function () { /* Web notification không được làm gián đoạn trang hiện tại. */ });
      };
      setInterval(refreshNotificationCount, 20000);
    }

    /* Tự ẩn thông báo flash sau 4 giây */
    $$('#flashRegion .toast').forEach(function (t) {
      setTimeout(function () {
        t.style.transition = 'opacity 300ms';
        t.style.opacity = '0';
        setTimeout(function () { t.remove(); }, 320);
      }, 4000);
    });

    /* Đồng bộ xem trước CV (trang /candidate/profile) */
    var cvForm = $('#cvForm');
    if (cvForm) {
      var set = function (id, val) { var el = $('#' + id); if (el) el.textContent = val || ''; };
      var sync = function () {
        var from = function (inputId, targetId) { var i = $('#' + inputId); if (i) { set(targetId, i.value); } };
        from('cvTitle', 'pvRole');
        from('cvPhone', 'pvPhone');
        var skills = ($('#cvSkills') || {}).value || '';
        var box = $('#pvSkills');
        if (box) {
          box.replaceChildren();
          var values = skills.split(',').map(function (s) { return s.trim(); }).filter(Boolean).slice(0, 6);
          if (!values.length) {
            var empty = document.createElement('span');
            empty.className = 'small text-muted';
            empty.textContent = 'Chưa có kỹ năng';
            box.appendChild(empty);
          } else {
            values.forEach(function (value) {
              var chip = document.createElement('span');
              chip.className = 'chip';
              chip.textContent = value;
              box.appendChild(chip);
            });
          }
        }
      };
      $$('#cvForm input, #cvForm textarea').forEach(function (i) { i.addEventListener('input', sync); });
      sync();
    }

    /* Toggle thông tin công ty khi đăng ký NTD */
    var roleRadios = $$('input[name="role"]');
    if (roleRadios.length) {
      var updateRole = function () {
        var employer = ($('input[name="role"]:checked') || {}).value === 'EMPLOYER';
        var box = $('#companyFields');
        if (box) { box.style.display = employer ? '' : 'none'; }
      };
      roleRadios.forEach(function (r) { r.addEventListener('change', updateRole); });
      updateRole();
    }
  });
})();
