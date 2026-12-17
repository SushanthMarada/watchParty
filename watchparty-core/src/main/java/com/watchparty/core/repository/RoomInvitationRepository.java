package com.watchparty.core.repository;

import com.watchparty.core.entity.RoomInvitationDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RoomInvitationRepository extends MongoRepository<RoomInvitationDocument, String> {
    Optional<RoomInvitationDocument> findByInviteToken(String inviteToken);
    List<RoomInvitationDocument> findByRoomId(String roomId);
    List<RoomInvitationDocument> findByRoomIdAndPhoneNumberE164(String roomId, String phoneNumberE164);
}
