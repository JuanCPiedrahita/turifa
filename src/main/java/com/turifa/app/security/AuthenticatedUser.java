package com.turifa.app.security;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.core.user.OAuth2User;

import com.turifa.app.model.User;

public final class AuthenticatedUser implements UserDetails, CredentialsContainer, OAuth2User {

	private final Long id;
	private final String fullName;
	private final String email;
	private final String status;
	private final List<String> roleCodes;
	private final List<GrantedAuthority> authorities;
	private final Map<String, Object> attributes;
	private String passwordHash;

	public AuthenticatedUser(User user) {
		this(user, Map.of());
	}

	public AuthenticatedUser(User user, Map<String, Object> attributes) {
		this.id = user.getId();
		this.fullName = user.getFullName();
		this.email = user.getEmail();
		this.passwordHash = user.getPasswordHash();
		this.status = user.getStatus();
		this.attributes = Collections.unmodifiableMap(new HashMap<>(attributes));
		this.roleCodes = user.getRoles().stream()
				.map(role -> role.getRoleCode())
				.sorted()
				.toList();
		this.authorities = roleCodes.stream()
				.<GrantedAuthority>map(role -> new SimpleGrantedAuthority(
						role.startsWith("ROLE_") ? role : "ROLE_" + role))
				.toList();
	}

	public Long getId() {
		return id;
	}

	public String getFullName() {
		return fullName;
	}

	public String getEmail() {
		return email;
	}

	public List<String> getRoleCodes() {
		return roleCodes;
	}

	@Override
	public Map<String, Object> getAttributes() {
		return attributes;
	}

	@Override
	public String getName() {
		return String.valueOf(id);
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return authorities;
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	@Override
	public String getUsername() {
		return email;
	}

	@Override
	public boolean isAccountNonExpired() {
		return true;
	}

	@Override
	public boolean isAccountNonLocked() {
		return !"LOCKED".equals(status);
	}

	@Override
	public boolean isCredentialsNonExpired() {
		return true;
	}

	@Override
	public boolean isEnabled() {
		return "ACTIVE".equals(status);
	}

	@Override
	public void eraseCredentials() {
		passwordHash = null;
	}
}
