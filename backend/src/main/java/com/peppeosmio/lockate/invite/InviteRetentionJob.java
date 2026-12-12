package com.peppeosmio.lockate.invite;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes the expired invites, which every read already leaves out, so the table stays small. */
@Slf4j
@Component
public class InviteRetentionJob {

  private final InviteService inviteService;

  public InviteRetentionJob(InviteService inviteService) {
    this.inviteService = inviteService;
  }

  @Scheduled(cron = "${lockate.retention.anonymous-group.location.cron:0 0 0 * * *}")
  public void deleteExpiredInvites() {
    var deleted = inviteService.deleteExpiredInvites();
    log.info("[RetentionJob] Deleted {} expired invites", deleted);
  }
}
