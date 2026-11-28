package com.duotodo.service;

import static org.mockito.Mockito.verify;

import com.duotodo.domain.EventRaised;
import com.duotodo.entity.EventType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EventPushListenerTest {

    @Mock
    private NotifyService notifyService;

    @InjectMocks
    private EventPushListener listener;

    @Test
    @DisplayName("事件被抬起来就交给 NotifyService 推送")
    void delegatesToNotifyService() {
        EventRaised raised = new EventRaised(300L, 7L, 9L, 9L, EventType.COMPLETED, 100L,
                com.duotodo.common.PushTemplate.DAILY);

        listener.onEventRaised(raised);

        verify(notifyService).push(raised);
    }
}
