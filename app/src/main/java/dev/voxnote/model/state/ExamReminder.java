package dev.voxnote.model.state;

/** A lesson with paragraphs marked "Viene en el examen", for the notice in Inicio (§10.5). */
public record ExamReminder(long lessonId, String title, String subjectName, int marks) {}
