//! Cosine-distance DBSCAN clustering over L2-normalized face embeddings (128-D / 512-D).

#[derive(Debug, Clone, uniffi::Record)]
pub struct EmbeddingItem {
    pub id: i64,
    pub vector: Vec<f32>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct ClusterAssignment {
    pub id: i64,
    /// Cluster index (`0, 1, 2...`), or `-1` for unclustered noise/outliers.
    pub cluster_id: i32,
}

fn unit_cosine_distance(a: &[f32], b: &[f32]) -> f32 {
    if a.len() != b.len() || a.is_empty() {
        return 1.0;
    }
    let dot: f32 = a.iter().zip(b.iter()).map(|(x, y)| x * y).sum();
    (1.0 - dot).clamp(0.0, 2.0)
}

fn region_query(
    normalized: &[Option<Vec<f32>>],
    origin_idx: usize,
    epsilon: f32,
) -> Vec<usize> {
    let Some(origin) = normalized[origin_idx].as_deref() else {
        return Vec::new();
    };
    let mut neighbors = Vec::new();
    for (idx, item) in normalized.iter().enumerate() {
        if let Some(vec) = item.as_deref() {
            if unit_cosine_distance(origin, vec) <= epsilon {
                neighbors.push(idx);
            }
        }
    }
    neighbors
}

/// Clusters L2-normalized face embeddings using DBSCAN.
/// `epsilon`: max cosine distance (smaller = stricter match). `min_points`: minimum cluster density.
#[uniffi::export]
pub fn cluster_face_embeddings(
    items: Vec<EmbeddingItem>,
    epsilon: f32,
    min_points: u32,
) -> Vec<ClusterAssignment> {
    let n = items.len();
    let min_pts = min_points.max(1) as usize;
    let normalized: Vec<Option<Vec<f32>>> = items
        .iter()
        .map(|item| {
            if item.vector.is_empty() || item.vector.iter().any(|v| !v.is_finite()) {
                return None;
            }
            let norm = item.vector.iter().map(|v| v * v).sum::<f32>().sqrt();
            if norm <= 1e-8 || !norm.is_finite() {
                return None;
            }
            Some(item.vector.iter().map(|v| v / norm).collect())
        })
        .collect();
    let mut visited = vec![false; n];
    let mut labels = vec![-1i32; n];
    let mut next_cluster = 0i32;

    for i in 0..n {
        if visited[i] || normalized[i].is_none() {
            visited[i] = true;
            continue;
        }
        visited[i] = true;
        let neighbors = region_query(&normalized, i, epsilon);
        if neighbors.len() < min_pts {
            labels[i] = -1;
            continue;
        }

        let cluster_id = next_cluster;
        next_cluster += 1;
        labels[i] = cluster_id;

        let mut in_queue = vec![false; n];
        for &nb in &neighbors {
            in_queue[nb] = true;
        }
        let mut queue = neighbors;
        let mut cursor = 0usize;
        while cursor < queue.len() {
            let candidate = queue[cursor];
            cursor += 1;
            if !visited[candidate] {
                visited[candidate] = true;
                let sub_neighbors = region_query(&normalized, candidate, epsilon);
                if sub_neighbors.len() >= min_pts {
                    for nb in sub_neighbors {
                        if !in_queue[nb] {
                            in_queue[nb] = true;
                            queue.push(nb);
                        }
                    }
                }
            }
            if labels[candidate] == -1 {
                labels[candidate] = cluster_id;
            }
        }
    }

    items
        .into_iter()
        .zip(labels)
        .map(|(item, cluster_id)| ClusterAssignment {
            id: item.id,
            cluster_id,
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clusters_two_people_and_rejects_outlier() {
        let items = vec![
            EmbeddingItem {
                id: 1,
                vector: vec![1.0, 0.0, 0.0],
            },
            EmbeddingItem {
                id: 2,
                vector: vec![0.99, 0.05, 0.0],
            },
            EmbeddingItem {
                id: 3,
                vector: vec![0.0, 1.0, 0.0],
            },
            EmbeddingItem {
                id: 4,
                vector: vec![0.04, 0.99, 0.0],
            },
            EmbeddingItem {
                id: 5,
                vector: vec![0.0, 0.0, 1.0], // outlier
            },
        ];

        let out = cluster_face_embeddings(items, 0.12, 2);
        let c1 = out.iter().find(|a| a.id == 1).unwrap().cluster_id;
        let c2 = out.iter().find(|a| a.id == 2).unwrap().cluster_id;
        let c3 = out.iter().find(|a| a.id == 3).unwrap().cluster_id;
        let c4 = out.iter().find(|a| a.id == 4).unwrap().cluster_id;
        let c5 = out.iter().find(|a| a.id == 5).unwrap().cluster_id;

        assert_eq!(c1, c2);
        assert_eq!(c3, c4);
        assert_ne!(c1, c3);
        assert_eq!(c5, -1);
    }

    #[test]
    fn handles_empty_embeddings() {
        assert!(cluster_face_embeddings(Vec::new(), 0.2, 2).is_empty());
    }
}
