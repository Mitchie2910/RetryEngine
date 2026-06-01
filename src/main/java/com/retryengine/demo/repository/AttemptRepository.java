package com.retryengine.demo.repository;

import com.retryengine.demo.entity.Attempt;
import com.retryengine.demo.entity.Request;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AttemptRepository extends JpaRepository<Attempt, UUID>{
}
