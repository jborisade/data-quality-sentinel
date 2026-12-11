package com.hackcamp.data_quality_sentinel.config;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** This class will print the app link when it starts. */
@Component
public class StartupLink {
    @EventListener(ApplicationReadyEvent.class)
    public void printLink() {
        System.out.println("App running at: http://localhost:8080");
    }
}