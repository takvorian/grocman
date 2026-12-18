/**
 * One way around "JPQL/Criteria only" per class (H-b); {@code MetadataReaderElsewhere} reads only metadata but is not
 * the one class allowed to touch raw JDBC.
 */
package archfixture.nativesql;
