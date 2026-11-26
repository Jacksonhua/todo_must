package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.duotodo.mapper.CommentMapper;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.SysUserMapper;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EventLookupsTest {

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private CompletionMapper completionMapper;

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    private EventLookups lookups;

    @BeforeEach
    void setUp() {
        lookups = new EventLookups(goalMapper, completionMapper, commentMapper, sysUserMapper);
    }

    @Test
    @DisplayName("空输入直接返回空 Map，不查库")
    void emptyInputSkipsQueries() {
        assertThat(lookups.goals(List.of())).isEmpty();
        assertThat(lookups.completions(List.of())).isEmpty();
        assertThat(lookups.comments(List.of())).isEmpty();
        assertThat(lookups.supervisedUsers(List.of())).isEmpty();
        assertThat(lookups.users(Set.of())).isEmpty();

        // 一页事件没有任何关联 id 时，多打四条 in 查询纯属浪费
        verifyNoInteractions(goalMapper, completionMapper, commentMapper, sysUserMapper);
    }
}
