package com.raghunath.hotelview.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String SECRET_KEY;

    // 2 Minutes for testing as requested
    private final long ACCESS_TOKEN_VALIDITY = 1000L * 60 * 15;
    private final long REFRESH_TOKEN_VALIDITY = 1000L * 60 * 60 * 24 * 7; // 7 days

    private Key getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(SECRET_KEY);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    // REMOVED 'Long version' to match your Service calls
    public String generateAccessToken(String userId, String hotelId, String role, String userType) {
        return Jwts.builder()
                .setClaims(Map.of("hotelId", hotelId, "role", role, "userType", userType))
                .setSubject(userId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + ACCESS_TOKEN_VALIDITY))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    // REMOVED 'Long version' to match your Service calls
    public String generateRefreshToken(String userId, String hotelId, String role, String userType) {
        return Jwts.builder()
                .setClaims(Map.of("hotelId", hotelId, "role", role, "userType", userType))
                .setSubject(userId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + REFRESH_TOKEN_VALIDITY))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    // Helper to extract all claims
    private Claims extractAllClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public String generateEmployeeAccessToken(
            String employeeId,
            String hotelId,
            String role,
            String userType,
            long tokenVersion
    ) {

        return generateEmployeeToken(
                employeeId,
                hotelId,
                role,
                userType,
                tokenVersion,
                "ACCESS",
                15 * 60 * 1000L
        );
    }

    public String generateEmployeeRefreshToken(
            String employeeId,
            String hotelId,
            String role,
            String userType,
            long tokenVersion
    ) {

        return generateEmployeeToken(
                employeeId,
                hotelId,
                role,
                userType,
                tokenVersion,
                "REFRESH",
                7 * 24 * 60 * 60 * 1000L
        );
    }

    private String generateEmployeeToken(
            String employeeId,
            String hotelId,
            String role,
            String userType,
            long tokenVersion,
            String tokenType,
            long expirationMillis
    ) {

        Date now = new Date();

        return Jwts.builder()

                .setId(UUID.randomUUID().toString())

                .setSubject(employeeId)

                .claim("hotelId", hotelId)

                .claim("role", role)

                .claim("userType", userType)

                .claim("tokenVersion", tokenVersion)

                .claim("tokenType", tokenType)

                .setIssuedAt(now)

                .setExpiration(
                        new Date(
                                now.getTime() + expirationMillis
                        )
                )

                .signWith(
                        getSigningKey(),
                        SignatureAlgorithm.HS256
                )

                .compact();
    }

    public String extractTokenType(String token) {

        Claims claims = Jwts.parserBuilder()

                .setSigningKey(getSigningKey())

                .build()

                .parseClaimsJws(token)

                .getBody();

        return claims.get("tokenType", String.class);
    }

    public long extractTokenVersion(String token) {

        Claims claims = Jwts.parserBuilder()

                .setSigningKey(getSigningKey())

                .build()

                .parseClaimsJws(token)

                .getBody();

        Object version = claims.get("tokenVersion");

        if (version == null) {

            return 1L;
        }

        if (version instanceof Number number) {

            return number.longValue();
        }

        return Long.parseLong(version.toString());
    }

    public String extractUserId(String token) {
        return extractAllClaims(token).getSubject();
    }

    public String extractHotelId(String token) {
        return extractAllClaims(token).get("hotelId", String.class);
    }

    public String extractRole(String token) {
        return extractAllClaims(token).get("role", String.class);
    }

    public String extractUserType(String token) {
        return extractAllClaims(token).get("userType", String.class);
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder().setSigningKey(getSigningKey()).build().parseClaimsJws(token);
            return true;
        } catch (Exception e) {
            log.warn("JWT validation failed: {}", e.getMessage());
            return false;
        }
    }

    // Customer Module

    public String generateCustomerAccessToken(String customerId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", "CUSTOMER");

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(customerId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + ACCESS_TOKEN_VALIDITY))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    public String generateCustomerRefreshToken(String customerId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", "CUSTOMER");

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(customerId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + REFRESH_TOKEN_VALIDITY))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    public String generateDeliveryBoyAccessToken(String deliveryBoyId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", "DELIVERY_BOY");

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(deliveryBoyId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + ACCESS_TOKEN_VALIDITY))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    public String generateDeliveryBoyRefreshToken(String deliveryBoyId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", "DELIVERY_BOY");

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(deliveryBoyId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + REFRESH_TOKEN_VALIDITY))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }
}