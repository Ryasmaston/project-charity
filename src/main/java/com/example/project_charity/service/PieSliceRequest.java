package com.example.project_charity.service;

// One slice of a pie as the caller asks for it: which charity, and what share of the pie
public record PieSliceRequest(Long charityId, Integer percentage) {
}
