# Multi-stage build for ultra-small (~25MB) production container
FROM rust:1.83-slim-bookworm AS builder

WORKDIR /app

# Cache dependencies first
COPY Cargo.toml ./
RUN mkdir -p src && echo "fn main() {}" > src/main.rs
RUN cargo build --release && rm -rf src

# Copy actual source and build release binary
COPY src ./src
RUN touch src/main.rs && cargo build --release

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && useradd -m -u 10001 edusync

WORKDIR /app
COPY --from=builder /app/target/release/edusync-backend /app/edusync-backend

USER edusync
EXPOSE 8080

ENV PORT=8080
ENV RUST_LOG=info

CMD ["/app/edusync-backend"]
