package com.turifa.app.enums;

public enum TicketSalesMode {
	BOTH,
	PACKAGES,
	INDIVIDUAL;

	public static boolean isPackageSize(int count) {
		return count == 10 || count == 20 || count == 50;
	}

	public boolean allowsPackages() {
		return this != INDIVIDUAL;
	}
}
