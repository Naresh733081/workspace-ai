package com.example.workspace.ai.dashboard;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@AllArgsConstructor
@Data
@NoArgsConstructor
public class DeptListDTO {
    private List<Integer> sanction;
    private List<Integer> exec;
    private List<String> ddo;
}