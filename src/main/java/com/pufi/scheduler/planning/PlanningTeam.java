package com.pufi.scheduler.planning;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class PlanningTeam {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    protected PlanningTeam() {}

    public PlanningTeam(String name) {
        this.name = name;
    }

    public Long getId() { return id; }

    public String getName() { return name; }
}
