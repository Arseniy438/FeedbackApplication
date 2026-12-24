package com.example.feedback.auth;

public class DuplicateEmailException extends RuntimeException {
  public DuplicateEmailException() {
    super("Email is already registered");
  }
}
