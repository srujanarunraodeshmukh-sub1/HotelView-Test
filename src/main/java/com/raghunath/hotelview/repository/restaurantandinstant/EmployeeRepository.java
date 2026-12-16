package com.raghunath.hotelview.repository.restaurantandinstant;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeRepository
        extends MongoRepository<Employee, String> {

    // ==========================================
    // EXISTING METHODS - BACKWARD COMPATIBILITY
    // ==========================================

    Optional<Employee> findByUsername(String username);

    List<Employee> findAllByHotelId(String hotelId);

    boolean existsByUsername(String username);

    boolean existsByHotelIdAndUsername(
            String hotelId,
            String username
    );

    Long countByHotelIdAndIsActive(
            String hotelId,
            boolean isActive
    );

    long countByHotelIdAndRole(
            String hotelId,
            String role
    );

    // ==========================================
    // EMPLOYEE OWNERSHIP
    // ==========================================

    Optional<Employee> findByIdAndHotelId(
            String id,
            String hotelId
    );

    boolean existsByUsernameAndIdNot(
            String username,
            String id
    );

    // ==========================================
    // CURRENT EMPLOYEES
    // Includes legacy employees without archived
    // ==========================================

    @Query("""
        {
            'hotelId': ?0,
            'archived': { '$ne': true }
        }
        """)
    List<Employee> findCurrentEmployees(
            String hotelId
    );

    // ==========================================
    // ARCHIVED EMPLOYEES
    // ==========================================

    @Query("""
        {
            'hotelId': ?0,
            'archived': true
        }
        """)
    List<Employee> findArchivedEmployees(
            String hotelId
    );

    // ==========================================
    // CURRENT EMPLOYEE COUNT
    // ==========================================

    @Query(
            value = """
            {
                'hotelId': ?0,
                'archived': { '$ne': true }
            }
            """,
            count = true
    )
    long countCurrentEmployees(
            String hotelId
    );

    // ==========================================
    // ARCHIVED EMPLOYEE COUNT
    // ==========================================

    long countByHotelIdAndArchivedTrue(
            String hotelId
    );

    // ==========================================
    // ACTIVE EMPLOYEE COUNT
    // ==========================================

    @Query(
            value = """
            {
                'hotelId': ?0,
                'isActive': true,
                'archived': { '$ne': true }
            }
            """,
            count = true
    )
    long countActiveEmployees(
            String hotelId
    );
}