package com.sripaneeth.aidatabaseassistant.repository;

import com.sripaneeth.aidatabaseassistant.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentRepository extends JpaRepository<Student, Long> {


}