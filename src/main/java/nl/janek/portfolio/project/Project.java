package nl.janek.portfolio.project;

import java.util.List;

public record Project(
		long id,
		String title,
		String description,
		List<String> technologies,
		String challenge,
		String approach,
		String outcome
) {
}
