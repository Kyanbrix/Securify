package com.github.kyanbrix.restapi.repository;

import com.github.kyanbrix.restapi.VerificationRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VerificationRecordRepository extends JpaRepository<VerificationRecord, Long> {

    List<VerificationRecord> findByDiscordUserId(String discordUserId);

    /** Other accounts verified from this browser, earliest first. */
    List<VerificationRecord> findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc(String visitorId, String discordUserId);

    /** Other accounts verified from this network, earliest first. */
    List<VerificationRecord> findByIpHashAndDiscordUserIdNotOrderByVerifiedAtAsc(String ipHash, String discordUserId);
}
