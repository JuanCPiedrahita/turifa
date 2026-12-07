package com.turifa.app.service;

import java.util.Locale;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.turifa.app.repository.UserRepository;
import com.turifa.app.security.AuthenticatedUser;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {

	private final UserRepository userRepository;

	public DatabaseUserDetailsService(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@Override
	public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
		String email = username.trim().toLowerCase(Locale.ROOT);
		return userRepository.findByEmailIgnoreCase(email)
				.map(AuthenticatedUser::new)
				.orElseThrow(() -> new UsernameNotFoundException("Credenciales inválidas."));
	}
}
