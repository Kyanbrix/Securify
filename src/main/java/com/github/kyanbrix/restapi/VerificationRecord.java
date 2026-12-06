package com.github.kyanbrix.restapi;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** One verification: which account, from which browser (visitor ID) and network (IP hash), on what machine. */
@Entity
@Table(name = "verification_record")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VerificationRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "discord_user_id", nullable = false)
    private String discordUserId;

    private String username;

    @Column(name = "visitor_id", length = 64)
    private String visitorId;

    @Column(name = "ip_hash", length = 64)
    private String ipHash;

    @Column(length = 2000)
    private String specs;

    private Instant verifiedAt;
}
