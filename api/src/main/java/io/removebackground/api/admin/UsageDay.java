package io.removebackground.api.admin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Images of one day from one source, as a sum. */
@Entity
@Table(name = "usage_days")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UsageDay {

    @Id
    private String id;

    @Column(name = "usage_day", nullable = false)
    private String day;

    @Column(nullable = false)
    private String source;

    @Column(nullable = false)
    private long images;
}
