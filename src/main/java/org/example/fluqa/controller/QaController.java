package org.example.fluqa.controller;

import org.example.fluqa.model.Answer;
import org.example.fluqa.service.QaService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class QaController {

    private final QaService qaService;

    public QaController(QaService qaService) {
        this.qaService = qaService;
    }

    @CrossOrigin
    @GetMapping("/ask")
    public Answer ask(@RequestParam("q") String question) {
        return qaService.ask(question);
    }
}
