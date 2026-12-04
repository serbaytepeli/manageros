package com.manageros.core.meeting;

import com.manageros.core.common.persistence.OwnedRepository;
import java.util.List;
import java.util.UUID;

public interface MeetingNoteRepository extends OwnedRepository<MeetingNote> {

    List<MeetingNote> findAllByOwnerIdOrderByMeetingDateDescCreatedAtDesc(UUID ownerId);
}
