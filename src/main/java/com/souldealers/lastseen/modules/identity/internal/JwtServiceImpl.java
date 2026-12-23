package com.souldealers.lastseen.modules.identity.internal;

import com.souldealers.lastseen.modules.identity.SecurityUser;
import com.souldealers.lastseen.shared.JwtService;
import com.souldealers.lastseen.shared.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.souldealers.lastseen.shared.CustomMessages.JWT_EXC_MSG;

@Component
public class JwtServiceImpl implements JwtService {
    public static final String CREDENTIALS_VERSION_CLAIM = "cv";
    @Value("${secret-key}")
    private String secret;

    /** Seconds. 30 days, so people stay signed in; logout, password reset and deactivation still end it at once. */
    @Value("${jwt.access-token-expiry:2592000}")
    private long tokenExpirationTime;
    @Override
    public String extractEmail(String jwtToken) {
        return extractSingleClaim(jwtToken, Claims::getSubject);
    }

    public <T> T extractSingleClaim(String jwtToken, Function<Claims, T> claimsResolver) {
        try {
            final Claims claims = extractAllClaims(jwtToken);
            return claimsResolver.apply(claims);
        } catch (Exception e) {
            throw new UnauthorizedException(JWT_EXC_MSG);
        }
    }
    private Claims extractAllClaims(String jwtToken){
        try{
            return Jwts
                    .parserBuilder()
                    .setSigningKey(getSignInKey())
                    .build()
                    .parseClaimsJws(jwtToken)
                    .getBody();
        } catch (Exception e ){
            throw new UnauthorizedException(JWT_EXC_MSG);
        }
    }

    private Key getSignInKey(){
        byte[] byteKey = Decoders.BASE64.decode(secret);
        return Keys.hmacShaKeyFor(byteKey);
    }

    public String generateToken(Map<String, Object> extraClaims, UserDetails userDetails) {
        Set<String> roles = userDetails.getAuthorities()
                .stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        extraClaims.put("role", String.join(",", roles));

        if (userDetails instanceof SecurityUser securityUser) {
            extraClaims.put(CREDENTIALS_VERSION_CLAIM,
                    securityUser.user().getCredentialsVersion());
        }

        return Jwts.builder()
                .setClaims(extraClaims)
                .setSubject(userDetails.getUsername())
                // Its own ID: otherwise two sign-ins in one second share a token, and logging out of one ends both.
                .setId(UUID.randomUUID().toString())
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + (tokenExpirationTime * 1000L))) // Convert seconds to milliseconds
                .signWith(getSignInKey(), SignatureAlgorithm.HS256)
                .compact();
    }
    public String generateToken(UserDetails userDetails) {
        return generateToken(new HashMap<>(), userDetails);
    }

    @Override
    public String extractSubject(String jwtToken) {
        return extractSingleClaim(jwtToken, Claims::getSubject);
    }

    public boolean isTokenValid(String jwtToken, UserDetails userDetails) {
        try {
            final String userEmail = extractEmail(jwtToken);
            return userEmail.equals(userDetails.getUsername()) && !isTokenExpired(jwtToken);
        } catch (UnauthorizedException exception) {
            return false;
        }
    }
    private boolean isTokenExpired(String jwtToken) {
        return extractExpiration(jwtToken).before(new Date());
    }
    public Date extractExpiration(String jwtToken) {
        return extractSingleClaim(jwtToken, Claims::getExpiration);
    }

    @Override
    public Integer extractCredentialsVersion(String jwtToken) {
        return extractSingleClaim(jwtToken,
                claims -> claims.get(CREDENTIALS_VERSION_CLAIM, Integer.class));
    }
}
