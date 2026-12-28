package com.peppeosmio.lockate.admin.controllers;

import static org.mockito.Mockito.verify;

import com.peppeosmio.lockate.admin.service.AdminGroupService;
import com.peppeosmio.lockate.anonymous_group.dto.AGAdminMemberUpdateDto;
import com.peppeosmio.lockate.anonymous_group.service.AnonymousGroupService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminAnonymousGroupControllerTest {

  @Mock private AnonymousGroupService anonymousGroupService;
  @Mock private AdminGroupService adminGroupService;

  private AdminAnonymousGroupController controller;

  @BeforeEach
  void setUp() {
    controller = new AdminAnonymousGroupController(anonymousGroupService, adminGroupService);
  }

  @Test
  void deleteGroup_existingGroup_delegatesToService() throws Exception {
    var groupId = UUID.randomUUID();

    controller.deleteGroup(groupId);

    verify(anonymousGroupService).deleteAnonymousGroupForAdmin(groupId);
  }

  @Test
  void deleteMember_existingMember_delegatesToService() throws Exception {
    var groupId = UUID.randomUUID();
    var memberId = UUID.randomUUID();

    controller.deleteMember(groupId, memberId);

    verify(anonymousGroupService).deleteMemberForAdmin(groupId, memberId);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void updateMember_delegatesToService(boolean isAGAdmin) throws Exception {
    var groupId = UUID.randomUUID();
    var memberId = UUID.randomUUID();

    controller.updateMember(groupId, memberId, new AGAdminMemberUpdateDto(isAGAdmin));

    verify(anonymousGroupService).setMemberAdminForAdmin(groupId, memberId, isAGAdmin);
  }
}
