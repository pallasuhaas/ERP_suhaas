package com.studenthub.notification_service.analytics;

import com.studenthub.notification_service.data.model.*;
import com.studenthub.notification_service.data.repository.ChatThreadRepository;
import com.studenthub.notification_service.data.repository.SupportTicketRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Management "Exceptions": parents waiting for the school.
 *
 *  TICKET_STALE      an OPEN or IN_PROGRESS ticket with no activity (reply or status change) for more than 3 days.
 *                    HIGH after 7 days, else MEDIUM
 *  CHAT_UNANSWERED   an open chat thread whose latest parent message is unread by the school for more than 24 h.
 *                    HIGH after 72 h, else MEDIUM
 */
@Service
public class CommunicationExceptionsService {

    static final int TICKET_STALE_DAYS = 3;
    static final int CHAT_UNREAD_HOURS = 24;

    private final SupportTicketRepository ticketRepository;
    private final ChatThreadRepository threadRepository;

    public CommunicationExceptionsService(SupportTicketRepository ticketRepository, ChatThreadRepository threadRepository) {
        this.ticketRepository = ticketRepository;
        this.threadRepository = threadRepository;
    }

    public ServiceExceptions find(LocalDateTime now) {
        List<ExceptionItem> items = new ArrayList<>();

        for (SupportTicket t : ticketRepository.findAll()) {
            if (t.getStatus() != TicketStatus.OPEN && t.getStatus() != TicketStatus.IN_PROGRESS) continue;
            LocalDateTime last = t.getUpdatedAt() != null ? t.getUpdatedAt() : t.getCreatedAt();
            if (last == null || last.isAfter(now)) continue;
            long idleHours = Duration.between(last, now).toHours();
            if (idleHours <= TICKET_STALE_DAYS * 24L) continue;
            long idleDays = idleHours / 24;
            boolean answered = t.getStatus() == TicketStatus.IN_PROGRESS;
            items.add(new ExceptionItem("TICKET_STALE", idleDays > 7 ? "HIGH" : "MEDIUM",
                    "Ticket #" + t.getTicketId() + (answered ? " in progress" : " unanswered") + " for " + idleDays + " days",
                    (t.getCategory() != null ? t.getCategory() + " · " : "") + t.getSubject()
                            + (t.getParentName() != null ? " · from " + t.getParentName() : ""),
                    t.getStudentId(), "TICKET", t.getTicketId(), null, idleDays, last.toLocalDate()));
        }

        for (ChatThread c : threadRepository.findAll()) {
            if (c.getStatus() != ThreadStatus.OPEN || c.getUnreadByAdmin() == null || c.getUnreadByAdmin() <= 0) continue;
            LocalDateTime last = c.getLastMessageAt();
            if (last == null || last.isAfter(now)) continue;
            long hours = Duration.between(last, now).toHours();
            if (hours < CHAT_UNREAD_HOURS) continue;
            long days = hours / 24;
            items.add(new ExceptionItem("CHAT_UNANSWERED", hours >= 72 ? "HIGH" : "MEDIUM",
                    c.getUnreadByAdmin() + " unread parent " + (c.getUnreadByAdmin() == 1 ? "message" : "messages") + " for "
                            + (days >= 1 ? days + (days == 1 ? " day" : " days") : hours + " h"),
                    (c.getDepartment() != null ? c.getDepartment() + " · " : "") + (c.getSubject() != null ? c.getSubject() : "Chat"),
                    c.getStudentId(), "CHAT_THREAD", c.getThreadId(), null, days, last.toLocalDate()));
        }
        return new ServiceExceptions("notification", now, items, Map.of());
    }
}
