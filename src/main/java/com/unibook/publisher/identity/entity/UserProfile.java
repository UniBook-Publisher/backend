package com.unibook.publisher.identity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "user_profiles")
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
public class UserProfile implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, name = "display_name")
    private String displayName;

    @Column(length = 1000)
    private String bio;

    @Column(name = "avatar_key", length = 1024)
    private String avatarKey;

    @Column(name = "preferred_locale", length = 16)
    private String preferredLocale;

    @OneToOne
    @JoinColumn(name = "user_id", referencedColumnName = "id", unique = true, nullable = false)
    private User user;

    // Публічне посилання на аватарку, яке віддає GET /api/v1/users/{id}/avatar
    public String getAvatarUrl() {
        if (avatarKey == null || user == null || user.getId() == null)
            return null;

        return "/api/v1/users/" + user.getId() + "/avatar";
    }
}
