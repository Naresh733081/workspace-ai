package com.example.workspace.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class WorkspaceAiApplication {

	public static void main(String[] args) {
		SpringApplication.run(WorkspaceAiApplication.class, args);
	}

}
